package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Builds shareable HTTPS URLs under BitChord Desktop's own share domain. */
internal object DesktopShareLinks {
    const val DEFAULT_BASE_URL = "https://share.bitchord-desktop.my.id"

    fun baseUrl(): String {
        val raw = System.getProperty("bitchord.share.url")?.takeIf(String::isNotBlank)
            ?: System.getenv("BITCHORD_SHARE_URL")?.takeIf(String::isNotBlank)
            ?: DEFAULT_BASE_URL
        return raw.trim().trimEnd('/')
    }

    fun songUrl(song: Song): String {
        val base = baseUrl()
        val id = song.videoId.trim()
        if (DesktopSearchClient.isVideoId(id)) {
            return "$base/track/${encodeSegment(id)}"
        }
        val query = encodeQuery(
            "t" to song.title.trim().take(160),
            "a" to song.artist.trim().take(120),
        )
        return if (query.isNotEmpty()) "$base/track/search?$query" else "$base/track/search"
    }

    fun collectionUrl(collection: DesktopCollection): String? {
        val base = baseUrl()
        val id = collection.browseId.trim()
        if (id.isBlank()) return null
        return when (collection.type) {
            BrowseType.PLAYLIST -> {
                val clean = id.removePrefix("VL")
                val titleQ = encodeQuery("t" to collection.title.trim().take(160))
                if (titleQ.isNotEmpty()) "$base/playlist/${encodeSegment(clean)}?$titleQ"
                else "$base/playlist/${encodeSegment(clean)}"
            }
            BrowseType.ALBUM -> {
                val metaQ = encodeQuery(
                    "t" to collection.title.trim().take(160),
                    "a" to collection.subtitle.trim().take(120),
                )
                if (metaQ.isNotEmpty()) "$base/album/${encodeSegment(id)}?$metaQ"
                else "$base/album/${encodeSegment(id)}"
            }
            BrowseType.ARTIST -> {
                val nameQ = encodeQuery("t" to collection.title.trim().take(120))
                if (nameQ.isNotEmpty()) "$base/artist/${encodeSegment(id)}?$nameQ"
                else "$base/artist/${encodeSegment(id)}"
            }
            else -> null
        }
    }

    fun artistUrl(browseId: String, name: String): String {
        val base = baseUrl()
        val nameQ = encodeQuery("t" to name.trim().take(120))
        return if (nameQ.isNotEmpty()) "$base/artist/${encodeSegment(browseId.trim())}?$nameQ"
        else "$base/artist/${encodeSegment(browseId.trim())}"
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")

    private fun encodeQuery(vararg pairs: Pair<String, String>): String =
        pairs.filter { (_, v) -> v.isNotBlank() }
            .joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, StandardCharsets.UTF_8)}=${URLEncoder.encode(v, StandardCharsets.UTF_8)}"
            }
}

/** Parsed `bitchord://` (or share HTTPS) deep-link targets handled by BitChord Desktop. */
internal sealed interface DesktopDeepLink {
    data class Track(
        val videoId: String?,
        val title: String? = null,
        val artist: String? = null,
    ) : DesktopDeepLink

    data class Playlist(
        val playlistId: String,
        val title: String? = null,
    ) : DesktopDeepLink

    data class Album(
        val browseId: String,
        val title: String? = null,
        val artist: String? = null,
    ) : DesktopDeepLink

    data class Artist(
        val browseId: String,
        val name: String? = null,
    ) : DesktopDeepLink

    data class Party(
        val code: String,
        val serverUrl: String? = null,
    ) : DesktopDeepLink

    companion object {
        private val SHARE_HOSTS = setOf(
            "share.bitchord-desktop.my.id",
            "party.bitchord-desktop.my.id",
            "bitchord-desktop.my.id",
            "bitchord-desktop-party.efzyn.my.id",
            "bitchord-desktop.efzyn.my.id",
        )

        fun parse(raw: String?): DesktopDeepLink? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase().orEmpty()
            val segments: List<String> = when (scheme) {
                "bitchord" -> buildList {
                    uri.host?.takeIf(String::isNotBlank)?.let(::add)
                    uri.rawPath?.split('/')?.filter(String::isNotBlank)?.map(::decode)?.let(::addAll)
                }
                "https", "http" -> {
                    val host = uri.host?.lowercase().orEmpty()
                    val configuredHost = runCatching { URI(DesktopShareLinks.baseUrl()).host?.lowercase() }.getOrNull()
                    if (host !in SHARE_HOSTS && host != configuredHost) return null
                    uri.rawPath?.split('/')?.filter(String::isNotBlank)?.map(::decode).orEmpty()
                }
                else -> return null
            }
            if (segments.size < 2) return null
            val kind = segments[0].lowercase()
            val target = segments[1].trim()
            if (target.isEmpty()) return null
            val params = parseQuery(uri.rawQuery)

            return when (kind) {
                "track", "t", "song" -> {
                    val title = params["t"]?.takeIf(String::isNotBlank)
                    val artist = params["a"]?.takeIf(String::isNotBlank)
                    if (target.equals("search", ignoreCase = true)) {
                        if (title == null && artist == null) null
                        else Track(videoId = null, title = title, artist = artist)
                    } else {
                        Track(videoId = target, title = title, artist = artist)
                    }
                }
                "playlist", "p" -> {
                    val clean = target.removePrefix("VL").takeIf(String::isNotBlank) ?: return null
                    Playlist(playlistId = clean, title = params["t"]?.takeIf(String::isNotBlank))
                }
                "album", "a" -> Album(
                    browseId = target,
                    title = params["t"]?.takeIf(String::isNotBlank),
                    artist = params["a"]?.takeIf(String::isNotBlank),
                )
                "artist" -> Artist(
                    browseId = target,
                    name = params["t"]?.takeIf(String::isNotBlank),
                )
                "party", "invite" -> {
                    val code = target.uppercase().filter(Char::isLetterOrDigit)
                    if (code.length < 4) null
                    else Party(
                        code = code,
                        serverUrl = params["server"]?.takeIf {
                            it.startsWith("https://", ignoreCase = true) ||
                                it.startsWith("http://", ignoreCase = true)
                        },
                    )
                }
                else -> null
            }
        }

        private fun parseQuery(rawQuery: String?): Map<String, String> {
            if (rawQuery.isNullOrBlank()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (part in rawQuery.split('&')) {
                if (part.isBlank()) continue
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val key = decode(part.substring(0, eq))
                val value = decode(part.substring(eq + 1))
                out[key] = value
            }
            return out
        }

        private fun decode(raw: String): String =
            runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8) }.getOrDefault(raw)
    }
}

/**
 * Registers the `bitchord://` OS URI protocol handler for the current user session on startup
 * (covers Windows Portable ZIP and local Linux installs in addition to native installers).
 */
internal object DesktopProtocolHandler {
    private val attempted = AtomicBoolean(false)

    fun ensureRegisteredAsync() {
        if (!attempted.compareAndSet(false, true)) return
        thread(isDaemon = true, name = "BitChord-ProtocolReg") {
            runCatching {
                when {
                    DesktopPlatform.isWindows -> registerWindowsProtocol()
                    DesktopPlatform.isLinux -> registerLinuxProtocol()
                }
            }
        }
    }

    private fun registerWindowsProtocol() {
        val exe = ProcessHandle.current().info().command().orElse("").trim()
        if (exe.isEmpty() || !exe.endsWith("BitChord.exe", ignoreCase = true)) return
        if (!File(exe).isFile) return
        val baseKey = """HKCU\Software\Classes\bitchord"""
        val commandValue = "\"$exe\" \"%1\""
        runReg("add", baseKey, "/ve", "/t", "REG_SZ", "/d", "URL:BitChord Protocol", "/f")
        runReg("add", baseKey, "/v", "URL Protocol", "/t", "REG_SZ", "/d", "", "/f")
        runReg("add", """$baseKey\DefaultIcon""", "/ve", "/t", "REG_SZ", "/d", "\"$exe\",0", "/f")
        runReg("add", """$baseKey\shell\open\command""", "/ve", "/t", "REG_SZ", "/d", commandValue, "/f")
    }

    private fun runReg(vararg args: String) {
        val proc = ProcessBuilder(listOf("reg") + args)
            .redirectErrorStream(true)
            .start()
        proc.waitFor()
    }

    private fun registerLinuxProtocol() {
        val xdgData = System.getenv("XDG_DATA_HOME")?.takeIf(String::isNotBlank)
            ?: "${System.getProperty("user.home")}/.local/share"
        val userDesktop = Path.of(xdgData, "applications", "bitchord.desktop")
        val sysDesktop = Path.of("/usr/share/applications/bitchord.desktop")
        if (!Files.isRegularFile(userDesktop) && !Files.isRegularFile(sysDesktop)) return

        val query = ProcessBuilder("xdg-mime", "query", "default", "x-scheme-handler/bitchord")
            .redirectErrorStream(true)
            .start()
        val current = query.inputStream.bufferedReader().readText().trim()
        query.waitFor()
        if (current == "bitchord.desktop") return

        ProcessBuilder("xdg-mime", "default", "bitchord.desktop", "x-scheme-handler/bitchord")
            .redirectErrorStream(true)
            .start()
            .waitFor()
    }
}
