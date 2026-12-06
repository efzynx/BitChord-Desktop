package com.music.bitchord.desktop

import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlin.math.roundToInt
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Decoded artwork, kept to a budget.
 *
 * It used to be an unbounded map. Every distinct URL a session ever loaded stayed decoded for the
 * life of the process, so browsing Explore and Search for a while was hundreds of megabytes of
 * bitmaps nothing would ever ask for again — which is where the gigabyte people reported was going.
 */
internal object DesktopArtworkCache {

    /**
     * A sixth of the heap, within reason.
     *
     * Derived rather than fixed so the budget still makes sense against whatever `-Xmx` the
     * launcher was given, and clamped at both ends so a small heap still caches something and a
     * large one does not decide it may hold half a gigabyte of thumbnails.
     */
    internal val budgetBytes: Long =
        (Runtime.getRuntime().maxMemory() / 6).coerceIn(32L * 1024 * 1024, 128L * 1024 * 1024)

    /** Four bytes a pixel, which is what every format here decodes to. */
    private val images = DesktopByteBudgetLru<ImageBitmap>(budgetBytes) {
        it.width.toLong() * it.height.toLong() * 4L
    }

    internal val artworkDirectory: Path by lazy {
        val base = if (DesktopPlatform.isWindows) {
            DesktopSingleInstance.defaultStateDirectory()
        } else {
            val cacheHome = System.getenv("XDG_CACHE_HOME")?.takeIf(String::isNotBlank)
                ?: "${System.getProperty("user.home")}/.cache"
            Path.of(cacheHome, "bitchord")
        }
        base.resolve("artwork").also { runCatching { Files.createDirectories(it) } }
    }

    /** Everything held, dropped — what the Storage settings' "Clear image cache" does. */
    fun clear() {
        images.clear()
        runCatching {
            if (Files.isDirectory(artworkDirectory)) {
                Files.list(artworkDirectory).use { stream ->
                    stream.filter(Files::isRegularFile).forEach { Files.deleteIfExists(it) }
                }
            }
        }
    }

    /** Drops memory-heavy artwork entries when app goes idle or to background. */
    fun trimMemory() = images.trimTo(budgetBytes / 2)

    suspend fun load(
        url: String?,
        diskDir: Path = artworkDirectory,
        maxPx: Int? = null,
    ): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        val cacheKey = memoryCacheKey(url, maxPx)
        images.get(cacheKey)?.let { return it }

        if (isRemoteUrl(url)) {
            readFromDisk(url, diskDir)?.let { cachedBytes ->
                val decoded = decodeBitmap(cachedBytes, maxPx)
                if (decoded != null) {
                    images.put(cacheKey, decoded)
                    return decoded
                }
            }
        }

        val fetchedBytes = fetchBytes(url) ?: return null
        val decoded = decodeBitmap(fetchedBytes, maxPx) ?: return null
        if (isRemoteUrl(url)) {
            writeToDisk(url, fetchedBytes, diskDir)
        }
        images.put(cacheKey, decoded)
        return decoded
    }

    internal fun memoryCacheKey(url: String, maxPx: Int?): String =
        if (maxPx != null && maxPx > 0) "$url#px=$maxPx" else url

    internal fun scaledDimensions(width: Int, height: Int, maxPx: Int): Pair<Int, Int>? {
        if (width <= 0 || height <= 0 || maxPx <= 0) return null
        val longest = maxOf(width, height)
        if (longest <= maxPx) return null
        val scale = maxPx.toFloat() / longest.toFloat()
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun decodeBitmap(bytes: ByteArray, maxPx: Int?): ImageBitmap? {
        if (maxPx != null && maxPx > 0) {
            val downsampled = runCatching {
                val encoded = org.jetbrains.skia.Image.makeFromEncoded(bytes)
                try {
                    val target = scaledDimensions(encoded.width, encoded.height, maxPx)
                    if (target == null) {
                        encoded.toComposeImageBitmap()
                    } else {
                        val (targetW, targetH) = target
                        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(targetW, targetH)
                        try {
                            val paint = org.jetbrains.skia.Paint().apply { isAntiAlias = true }
                            try {
                                surface.canvas.drawImageRect(
                                    encoded,
                                    org.jetbrains.skia.Rect.makeWH(encoded.width.toFloat(), encoded.height.toFloat()),
                                    org.jetbrains.skia.Rect.makeWH(targetW.toFloat(), targetH.toFloat()),
                                    org.jetbrains.skia.SamplingMode.LINEAR,
                                    paint,
                                    false,
                                )
                            } finally {
                                paint.close()
                            }
                            val snapshot = surface.makeImageSnapshot()
                            try {
                                snapshot.toComposeImageBitmap()
                            } finally {
                                snapshot.close()
                            }
                        } finally {
                            surface.close()
                        }
                    }
                } finally {
                    encoded.close()
                }
            }.getOrNull()
            if (downsampled != null) return downsampled
        }
        return runCatching { bytes.decodeToImageBitmap() }.getOrNull()
    }

    /**
     * Fetches and persists artwork bytes to [diskDir] so downloaded Songs, Artists, and Albums
     * retain their covers when the app runs offline.
     */
    internal suspend fun cacheForOffline(
        url: String?,
        diskDir: Path = artworkDirectory,
        targetPixels: List<Int> = listOf(CARD_ART_PX, PLAYER_ART_PX, ROW_ART_PX),
    ): Boolean = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank() || !isRemoteUrl(url)) return@withContext false
        if (hasDiskEntry(url, diskDir)) return@withContext true

        val candidates = buildList {
            targetPixels.forEach { px ->
                url.artworkAt(px)?.let(::add)
            }
            add(url)
        }.distinct()

        for (candidate in candidates) {
            val bytes = fetchBytes(candidate) ?: continue
            if (bytes.isEmpty()) continue
            writeToDisk(url, bytes, diskDir)
            if (candidate != url) {
                writeToDisk(candidate, bytes, diskDir)
            }
            return@withContext true
        }
        false
    }

    /**
     * Returns raw image bytes for [url] from [diskDir] cache or remote HTTP, caching them to disk
     * when fetched so both offline playback and download metadata tagging can embed them.
     */
    internal suspend fun fetchArtworkBytes(
        url: String?,
        diskDir: Path = artworkDirectory,
        targetPixels: List<Int> = listOf(PLAYER_ART_PX, CARD_ART_PX),
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank()) return@withContext null
        if (isRemoteUrl(url)) {
            readFromDisk(url, diskDir)?.let { return@withContext it }
            val candidates = buildList {
                targetPixels.forEach { px ->
                    url.artworkAt(px)?.let(::add)
                }
                add(url)
            }.distinct()
            for (candidate in candidates) {
                val bytes = fetchBytes(candidate) ?: continue
                if (bytes.isEmpty()) continue
                writeToDisk(url, bytes, diskDir)
                if (candidate != url) {
                    writeToDisk(candidate, bytes, diskDir)
                }
                return@withContext bytes
            }
            return@withContext null
        }
        fetchBytes(url)?.takeIf { it.isNotEmpty() }
    }

    internal fun canonicalUrlKey(url: String): String = url
        .replace(Regex("""w\d+-h\d+"""), "w0-h0")
        .replace(Regex("""=s\d+"""), "=s0")
        .replace(Regex("""/(?:maxresdefault|sddefault|hqdefault|mqdefault)\.(jpg|webp)(\?.*)?$"""), "/default.$1")

    private fun isRemoteUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private fun hasDiskEntry(url: String, diskDir: Path): Boolean {
        val exact = diskPath(url, diskDir)
        if (Files.isRegularFile(exact) && runCatching { Files.size(exact) > 0 }.getOrDefault(false)) {
            return true
        }
        val canonical = diskPath(canonicalUrlKey(url), diskDir)
        return Files.isRegularFile(canonical) && runCatching { Files.size(canonical) > 0 }.getOrDefault(false)
    }

    private fun readFromDisk(url: String, diskDir: Path): ByteArray? {
        val exact = diskPath(url, diskDir)
        readIfNonEmpty(exact)?.let { return it }
        val canonical = canonicalUrlKey(url)
        if (canonical != url) {
            readIfNonEmpty(diskPath(canonical, diskDir))?.let { return it }
        }
        return null
    }

    private fun readIfNonEmpty(path: Path): ByteArray? = runCatching {
        if (Files.isRegularFile(path) && Files.size(path) > 0L) Files.readAllBytes(path) else null
    }.getOrNull()

    internal fun writeToDisk(url: String, bytes: ByteArray, diskDir: Path = artworkDirectory) {
        if (bytes.isEmpty()) return
        runCatching { Files.createDirectories(diskDir) }
        writeAtomically(diskPath(url, diskDir), bytes)
        val canonical = canonicalUrlKey(url)
        if (canonical != url) {
            writeAtomically(diskPath(canonical, diskDir), bytes)
        }
    }

    private fun writeAtomically(dest: Path, bytes: ByteArray) {
        runCatching {
            val tmp = dest.resolveSibling("${dest.fileName}.tmp")
            Files.write(tmp, bytes)
            runCatching {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun diskPath(key: String, diskDir: Path): Path {
        val hex = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return diskDir.resolve("$hex.img")
    }

    private fun fetchBytes(url: String): ByteArray? = runCatching {
        if (isRemoteUrl(url)) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "BitChord-Desktop")
                .build()
            DesktopDownloadHttp.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body.bytes()
            }
        } else {
            URI(url).toURL().openConnection().apply {
                connectTimeout = 10_000
                readTimeout = 10_000
            }.getInputStream().use { stream -> stream.readBytes() }
        }
    }.getOrNull()
}

/** Artwork, fetched at the size the surface drawing it actually needs. */
@Composable
fun DesktopArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    px: Int? = null,
    placeholder: ImageVector? = null,
) {
    val sized = if (px != null) url.artworkAt(px) else url
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = sized, key2 = px) {
        value = withContext(Dispatchers.IO) {
            DesktopArtworkCache.load(sized, maxPx = px)
        }
    }
    if (bitmap == null) {
        Box(
            modifier = modifier.background(Color(0xFF2B2B35)),
            contentAlignment = Alignment.Center,
        ) {
            if (placeholder != null) {
                Icon(
                    imageVector = placeholder,
                    contentDescription = contentDescription,
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxSize(0.38f),
                )
            }
        }
    } else {
        Image(
            painter = BitmapPainter(bitmap!!),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    }
}
