package com.music.bitchord.desktop

import com.music.bitchord.data.AppleCatalogue
import com.music.bitchord.data.Http
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.youTubeThumbnailFallback
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Resolves public HTTPS artwork URLs suitable for Discord Rich Presence.
 *
 * Discord's desktop IPC (`SET_ACTIVITY`) and gateway external-asset proxy require a publicly
 * reachable HTTP(S) URL at most [MAX_URL_LENGTH] characters long. Local `file://` thumbnails
 * (used by Local Music), LAN/VPN OpenSubsonic URLs, and tokenized `getCoverArt.view` URLs cannot
 * be fetched by Discord or would expose server credentials, so those fall back to verified iTunes
 * CDN artwork lookups.
 */
internal object DesktopDiscordArtwork {

    internal const val MAX_URL_LENGTH = 256
    private const val DIRECT_ART_PX = 480
    private const val ITUNES_ART_PX = 512
    private const val CACHE_SIZE = 128
    private const val LOOKUP_TIMEOUT_MS = 2_500L

    private val ITUNES_SIZE_REGEX = Regex("/\\d+x\\d+(bb\\.[a-zA-Z0-9]+)$")
    private val ARTIST_SPLIT_REGEX = Regex("(?:,|;|/|\\s+feat\\.?\\s+|\\s+ft\\.?\\s+|\\s*&\\s*|\\s+x\\s+)", RegexOption.IGNORE_CASE)
    private val TITLE_NOISE_REGEX = Regex("\\s*[\\[(](?:feat\\.?|ft\\.?|with|official|audio|video|lyric|lyrics|hd|hq|remaster|explicit).*?[\\])]", RegexOption.IGNORE_CASE)
    private val json = Json { ignoreUnknownKeys = true }

    private val shortTimeoutClient by lazy {
        Http.client.newBuilder()
            .callTimeout(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .connectTimeout(1_500L, TimeUnit.MILLISECONDS)
            .readTimeout(2_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    private val lookupCache = object : LinkedHashMap<String, String?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>) = size > CACHE_SIZE
    }

    private val ytProbeCache = object : LinkedHashMap<String, String>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > CACHE_SIZE
    }

    internal fun isPublicDiscordUrl(url: String?, videoId: String = ""): Boolean {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (trimmed.length > MAX_URL_LENGTH) return false
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return false

        val lower = trimmed.lowercase(Locale.ROOT)
        if (videoId.startsWith("subsonic:") || lower.contains("/rest/getcoverart")) {
            return false
        }

        val host = runCatching { URI(trimmed).host?.lowercase(Locale.ROOT) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return false
        return !isPrivateOrLocalHost(host)
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") ||
            host.endsWith(".internal") || host.endsWith(".home.arpa")
        ) {
            return true
        }
        if (':' in host) return true // literal IPv6 (e.g. ::1, fc00::/7)
        val octets = host.split('.')
        if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            val a = octets[0].toInt()
            val b = octets[1].toInt()
            return a == 0 ||
                a == 10 ||
                a == 127 ||
                (a == 100 && b in 64..127) ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168)
        }
        return false
    }

    internal fun resolveDirectArtworkUrl(song: Song): String? {
        val candidate = song.artworkAt(DIRECT_ART_PX)?.trim() ?: return null
        return candidate.takeIf { isPublicDiscordUrl(it, song.videoId) }
    }

    internal fun resolvePublicArtworkUrl(song: Song): String? {
        val direct = resolveDirectArtworkUrl(song)
        if (direct != null) {
            val fallback = youTubeThumbnailFallback(direct)
            if (fallback != null && fallback != direct) {
                return verifyYouTubeThumbnail(direct, fallback)
            }
            return direct
        }

        val cacheKey = lookupCacheKey(song.title, song.artist, song.albumName)
        if (cacheKey.isBlank()) return null
        synchronized(lookupCache) {
            if (lookupCache.containsKey(cacheKey)) {
                return lookupCache[cacheKey]
            }
        }

        val cleanTitle = cleanSearchTitle(song.title)
        val primaryArtist = extractPrimaryArtist(song.artist)
        val queries = buildList {
            if (song.artist.isNotBlank()) add("$cleanTitle ${song.artist}".trim())
            if (primaryArtist.isNotBlank() && primaryArtist != song.artist.trim()) {
                add("$cleanTitle $primaryArtist".trim())
            }
            if (song.artist.isBlank() && !song.albumName.isNullOrBlank()) {
                add("$cleanTitle ${song.albumName}".trim())
            }
        }.distinct()

        var anyNetworkSuccess = false
        var resolved: String? = null
        for (query in queries) {
            val body = fetchItunesSearchJson(query) ?: continue
            anyNetworkSuccess = true
            resolved = selectBestItunesArtwork(body, song.title, song.artist, song.albumName)
            if (resolved != null) break
        }

        if (anyNetworkSuccess) {
            synchronized(lookupCache) {
                lookupCache[cacheKey] = resolved
            }
        }
        return resolved
    }

    private fun verifyYouTubeThumbnail(upgradedUrl: String, fallbackUrl: String): String {
        synchronized(ytProbeCache) {
            ytProbeCache[upgradedUrl]?.let { return it }
        }
        val exists = runCatching {
            val req = Request.Builder().url(upgradedUrl).head().build()
            shortTimeoutClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrNull() ?: return fallbackUrl

        val chosen = if (exists) upgradedUrl else fallbackUrl
        synchronized(ytProbeCache) {
            ytProbeCache[upgradedUrl] = chosen
        }
        return chosen
    }

    private fun fetchItunesSearchJson(query: String): String? = runCatching {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8)
        val url = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=5"
        val req = Request.Builder().url(url).build()
        shortTimeoutClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body.string() else null
        }
    }.getOrNull()

    internal fun selectBestItunesArtwork(
        responseJson: String,
        trackTitle: String,
        trackArtist: String,
        albumName: String? = null,
    ): String? {
        val results = runCatching {
            json.parseToJsonElement(responseJson).jsonObject["results"]?.jsonArray
        }.getOrNull() ?: return null

        val targetTitleKey = AppleCatalogue.matchKey(cleanSearchTitle(trackTitle))
        val targetFullTitleKey = AppleCatalogue.matchKey(trackTitle)
        val targetArtistKeys = artistMatchKeys(trackArtist)
        val targetAlbumKey = albumName?.let(AppleCatalogue::matchKey)?.takeIf { it.isNotEmpty() }

        if (targetTitleKey.isEmpty() && targetFullTitleKey.isEmpty()) return null

        var bestUrl: String? = null
        var bestScore = 0
        for (element in results) {
            val row = runCatching { element.jsonObject }.getOrNull() ?: continue
            val rawArt = row["artworkUrl100"]?.jsonPrimitive?.content ?: continue
            val sizedArt = upgradeItunesArtwork(rawArt)
            if (!isPublicDiscordUrl(sizedArt)) continue

            val candTitle = row["trackName"]?.jsonPrimitive?.content.orEmpty()
            val candArtist = row["artistName"]?.jsonPrimitive?.content.orEmpty()
            val candAlbum = row["collectionName"]?.jsonPrimitive?.content.orEmpty()

            val candTitleKey = AppleCatalogue.matchKey(cleanSearchTitle(candTitle))
            val candFullTitleKey = AppleCatalogue.matchKey(candTitle)
            val candArtistKeys = artistMatchKeys(candArtist)

            val artistMatches = targetArtistKeys.isEmpty() ||
                targetArtistKeys.any { t ->
                    candArtistKeys.any { c ->
                        c == t || (t.length >= 3 && c.length >= 3 && (c.contains(t) || t.contains(c)))
                    }
                }
            if (!artistMatches) continue

            val exactTitle = candFullTitleKey == targetFullTitleKey || candTitleKey == targetTitleKey
            val partialTitle = candTitleKey.isNotEmpty() && targetTitleKey.isNotEmpty() &&
                (candTitleKey.contains(targetTitleKey) || targetTitleKey.contains(candTitleKey))
            if (!exactTitle && !partialTitle) continue

            var score = if (exactTitle) 10 else 5
            if (targetArtistKeys.isNotEmpty() && candArtistKeys.firstOrNull() == targetArtistKeys.firstOrNull()) {
                score += 4
            }
            if (targetAlbumKey != null) {
                val candAlbumKey = AppleCatalogue.matchKey(candAlbum)
                if (candAlbumKey == targetAlbumKey || candAlbumKey.contains(targetAlbumKey)) {
                    score += 3
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestUrl = sizedArt
            }
        }
        return bestUrl
    }

    internal fun upgradeItunesArtwork(rawUrl: String): String =
        rawUrl.replace(ITUNES_SIZE_REGEX, "/${ITUNES_ART_PX}x${ITUNES_ART_PX}$1")

    internal fun cleanSearchTitle(title: String): String =
        title.replace(TITLE_NOISE_REGEX, "").trim().ifEmpty { title.trim() }

    private fun extractPrimaryArtist(artist: String): String =
        artist.split(ARTIST_SPLIT_REGEX).firstOrNull()?.trim().orEmpty()

    private fun artistMatchKeys(artist: String): List<String> = buildList {
        val full = AppleCatalogue.matchKey(artist)
        if (full.isNotEmpty()) add(full)
        artist.split(ARTIST_SPLIT_REGEX)
            .map { AppleCatalogue.matchKey(it) }
            .filter { it.length >= 2 }
            .forEach { if (it !in this) add(it) }
    }

    private fun lookupCacheKey(title: String, artist: String, album: String?): String {
        val t = AppleCatalogue.matchKey(cleanSearchTitle(title))
        val a = AppleCatalogue.matchKey(artist)
        val al = album?.let(AppleCatalogue::matchKey).orEmpty()
        return "$a|$t|$al"
    }
}
