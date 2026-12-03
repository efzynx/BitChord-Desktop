package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import okhttp3.Request
import java.util.LinkedHashMap
import kotlin.math.abs

/**
 * Resolves HLS master playlists into single-variant video streams.
 *
 * Apple Music serves motion artwork (both artist banner clips and track canvases) as multi-variant
 * HLS master playlists (.m3u8) that bundle dozens of alternative streams (such as HEVC/H.265 up to 4K,
 * trick play streams, and multiple audio language feeds).
 *
 * Opening such master playlists directly in FFmpeg causes intense network probing and stream negotiation
 * stalls or timeouts. By resolving the master playlist into a dedicated AVC1/H.264 ~720p sub-variant,
 * FFmpeg opens and decodes video frames in milliseconds with low CPU usage.
 */
internal object DesktopHlsResolver {

    private const val CACHE_SIZE = 64
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

    private val cache = object : LinkedHashMap<String, String>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > CACHE_SIZE
    }

    /**
     * If [url] is an HLS master playlist, resolves and returns the direct URL of the best single-stream
     * variant (AVC1/H.264 at ~720p). If [url] is already a sub-variant or not an HLS playlist,
     * returns [url] as is.
     */
    fun resolve(url: String): String {
        if (!url.contains(".m3u8", ignoreCase = true)) return url
        synchronized(cache) { cache[url] }?.let { return it }

        val playlistText = fetchText(url) ?: return url
        if (!playlistText.contains("#EXT-X-STREAM-INF")) {
            // Already a media playlist (single stream)
            synchronized(cache) { cache[url] = url }
            return url
        }

        val resolved = parseBestVariant(url, playlistText) ?: url
        synchronized(cache) { cache[url] = resolved }
        return resolved
    }

    /**
     * Resolves an audio/live HLS master playlist into either its dedicated audio-only rendition
     * (`#EXT-X-MEDIA:TYPE=AUDIO`) or the lightest bandwidth audio-carrying variant so live playback
     * never wastes bandwidth downloading 1080p video segments.
     */
    fun resolveAudio(url: String, headers: Map<String, String> = emptyMap()): String {
        if (!isHlsUrl(url)) return url
        val playlistText = fetchText(url, headers) ?: return url
        if (!playlistText.contains("#EXT-X-STREAM-INF") && !playlistText.contains("#EXT-X-MEDIA:TYPE=AUDIO")) {
            return url
        }
        return parseAudioVariant(url, playlistText) ?: url
    }

    internal fun isHlsUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") ||
            lower.contains("/hls_playlist") ||
            lower.contains("mime=application%2fx-mpegurl") ||
            lower.contains("mime=application/x-mpegurl")
    }

    internal fun parseAudioVariant(masterUrl: String, playlistText: String): String? {
        val lines = playlistText.lines()
        val mediaAudio = ArrayList<Triple<Boolean, Boolean, String>>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-MEDIA:") && trimmed.contains("TYPE=AUDIO", ignoreCase = true)) {
                val uri = Regex("""URI="([^"]+)"""").find(trimmed)?.groupValues?.getOrNull(1)
                    ?.takeIf { it.isNotBlank() } ?: continue
                val isDefault = trimmed.contains("DEFAULT=YES", ignoreCase = true)
                val isAuto = trimmed.contains("AUTOSELECT=YES", ignoreCase = true)
                mediaAudio.add(Triple(isDefault, isAuto, resolveAbsoluteUri(masterUrl, uri)))
            }
        }
        if (mediaAudio.isNotEmpty()) {
            return mediaAudio.firstOrNull { it.first }?.third
                ?: mediaAudio.firstOrNull { it.second }?.third
                ?: mediaAudio.first().third
        }

        val variants = ArrayList<Triple<Int, String, String>>()
        var currentInf: String? = null
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-STREAM-INF:")) {
                currentInf = trimmed
            } else if (currentInf != null && trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                val bandwidth = Regex("""BANDWIDTH=(\d+)""").find(currentInf)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: Int.MAX_VALUE
                val codecs = Regex("""CODECS="([^"]+)"""").find(currentInf)?.groupValues?.getOrNull(1)?.lowercase()
                    .orEmpty()
                variants.add(Triple(bandwidth, codecs, resolveAbsoluteUri(masterUrl, trimmed)))
                currentInf = null
            }
        }
        if (variants.isEmpty()) return null

        val withAudio = variants.filter { (_, codecs, _) ->
            codecs.isBlank() || "mp4a" in codecs || "opus" in codecs || "aac" in codecs || "ac-3" in codecs || "ec-3" in codecs
        }.ifEmpty { variants }

        return withAudio.minByOrNull { it.first }?.third
    }

    private data class Variant(
        val codecs: String,
        val width: Int,
        val height: Int,
        val uri: String,
    )

    private fun parseBestVariant(masterUrl: String, playlistText: String): String? {
        val lines = playlistText.lines()
        val variants = ArrayList<Variant>()

        var currentInf: String? = null
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-STREAM-INF:")) {
                currentInf = trimmed
            } else if (currentInf != null && trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                val codecsMatch = Regex("""CODECS="([^"]+)"""").find(currentInf)
                val resMatch = Regex("""RESOLUTION=(\d+)x(\d+)""").find(currentInf)
                val codecs = codecsMatch?.groupValues?.get(1)?.lowercase() ?: ""
                val width = resMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val height = resMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0

                variants.add(Variant(codecs, width, height, resolveAbsoluteUri(masterUrl, trimmed)))
                currentInf = null
            }
        }

        if (variants.isEmpty()) return null

        // Filter for AVC1 / H.264 video streams
        val avcVariants = variants.filter { it.codecs.contains("avc1") || it.codecs.contains("h264") }
        val candidates = if (avcVariants.isNotEmpty()) avcVariants else variants

        // Prefer resolution closest to 720p height (ideal sweet spot for desktop banner clarity & performance)
        val best = candidates.minByOrNull { v ->
            val targetHeight = 720
            val h = if (v.height > 0) v.height else targetHeight
            abs(h - targetHeight)
        } ?: candidates.first()

        return best.uri
    }

    private fun resolveAbsoluteUri(masterUrl: String, relativeOrAbsolute: String): String = when {
        relativeOrAbsolute.startsWith("http://") || relativeOrAbsolute.startsWith("https://") -> relativeOrAbsolute
        relativeOrAbsolute.startsWith("/") -> {
            val scheme = masterUrl.substringBefore("://", "https")
            val host = masterUrl.substringAfter("://").substringBefore('/')
            "$scheme://$host$relativeOrAbsolute"
        }
        else -> "${masterUrl.substringBeforeLast('/')}/$relativeOrAbsolute"
    }

    private fun fetchText(url: String, headers: Map<String, String> = emptyMap()): String? = runCatching {
        val builder = Request.Builder().url(url)
        if (headers.isEmpty()) {
            builder.header("User-Agent", USER_AGENT)
        } else {
            headers.forEach { (k, v) -> builder.header(k, v) }
            if (!headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                builder.header("User-Agent", USER_AGENT)
            }
        }
        Http.client.newCall(builder.build()).execute().use { resp ->
            if (resp.isSuccessful) resp.body.string() else null
        }
    }.getOrNull()
}
