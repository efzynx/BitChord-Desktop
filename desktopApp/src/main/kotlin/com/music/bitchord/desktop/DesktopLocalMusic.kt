package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.util.Locale
import java.util.Optional
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/** Finds ordinary audio files without requiring an Android MediaStore. */
object DesktopLocalMusic {
    private val supportedExtensions = setOf("aac", "flac", "m4a", "mp3", "ogg", "opus", "wav", "webm")
    private const val PARALLEL_SCAN_THRESHOLD = 8
    private const val MAX_SCAN_WORKERS = 4

    fun scan(downloads: List<Song> = DesktopPersistence().downloads()): List<Song> {
        val filterNonMusic = DesktopPersistence().boolean(KEY_FILTER_NON_MUSIC_AUDIO, false)
        val unknownArtist = DesktopStrings["unknown_artist", "Unknown artist"]
        val candidatePaths = roots()
            .filter(Files::isDirectory)
            .flatMap { collectAudioPaths(it, filterNonMusic) }
            .distinctBy { it.toAbsolutePath().normalize() }
        val sidecarCache = ConcurrentHashMap<Path, Optional<String>>()
        val scanned = probePaths(candidatePaths, unknownArtist, sidecarCache)
        DesktopLocalMetadata.flushCache()
        return DesktopLocalMetadata.enrichWithDownloads(scanned, downloads)
            .sortedBy { it.title.lowercase() }
    }

    /**
     * Where to look: the chosen folder, or the usual two when none has been chosen.
     *
     * Android's equivalent is a document tree the listener grants, with "all audio folders" as the
     * unset state. There is no such permission on a desktop, so an unset folder means the two
     * places music actually lands.
     */
    internal fun roots(): List<Path> {
        val chosen = folder()
        if (chosen != null) return listOf(chosen)
        val home = Paths.get(System.getProperty("user.home"))
        return listOf(home.resolve("Music"), home.resolve("Downloads"))
    }

    /** The folder the listener picked, or null for all of them. */
    fun folder(): Path? = DesktopPersistence().string(KEY_LOCAL_MUSIC_FOLDER)
        .takeIf(String::isNotBlank)
        ?.let { runCatching { Paths.get(it) }.getOrNull() }
        ?.takeIf(Files::isDirectory)

    fun setFolder(path: Path?) {
        DesktopPersistence().saveString(KEY_LOCAL_MUSIC_FOLDER, path?.toAbsolutePath()?.toString().orEmpty())
    }

    /** What the Local Music settings row says underneath its title. */
    fun folderLabel(): String = folder()?.fileName?.toString() ?: "All audio folders"

    internal const val KEY_LOCAL_MUSIC_FOLDER = "local_music_folder"

    /**
     * Asks for a folder with the platform's own chooser.
     *
     * Swing's, not a drawn one: this is a file-system question, and the desktop already has an
     * answer for it that knows about bookmarks, hidden files and network mounts.
     */
    fun chooseFolder(): Path? = runCatching {
        val chooser = javax.swing.JFileChooser(folder()?.toFile() ?: java.io.File(System.getProperty("user.home")))
        chooser.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
        chooser.dialogTitle = "Local music folder"
        if (chooser.showOpenDialog(null) != javax.swing.JFileChooser.APPROVE_OPTION) return null
        chooser.selectedFile?.toPath()
    }.getOrNull()

    private fun collectAudioPaths(root: Path, filterNonMusic: Boolean): List<Path> = buildList {
        runCatching {
            Files.walk(root, 4).use { files ->
                files.filter(Files::isRegularFile)
                    .filter { it.extension.lowercase() in supportedExtensions }
                    .filter { !filterNonMusic || isMusic(it) }
                    .forEach(::add)
            }
        }
    }

    internal fun probePaths(
        paths: List<Path>,
        unknownArtist: String = DesktopStrings["unknown_artist", "Unknown artist"],
        sidecarCache: ConcurrentHashMap<Path, Optional<String>> = ConcurrentHashMap(),
    ): List<Song> {
        if (paths.isEmpty()) return emptyList()
        val workerCount = minOf(
            MAX_SCAN_WORKERS,
            Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
        )
        if (paths.size < PARALLEL_SCAN_THRESHOLD || workerCount <= 1) {
            return paths.map { it.toSong(unknownArtist, sidecarCache) }
        }
        val pool = Executors.newFixedThreadPool(workerCount) { runnable ->
            Thread(runnable, "BitChord-local-scan").apply { isDaemon = true }
        }
        return try {
            val futures = paths.map { path ->
                pool.submit(Callable { path.toSong(unknownArtist, sidecarCache) })
            }
            futures.map { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Android reads MediaStore's `IS_MUSIC`, `IS_ALARM`, `IS_NOTIFICATION` and `IS_RINGTONE` flags
     * and a 30-second floor. A filesystem states none of that, so the same intent is read off the
     * name, the folder and the size — a clip short enough to be a system sound is a small file,
     * and probing every track's real duration would mean decoding the whole library on every scan.
     */
    internal fun isMusic(path: Path): Boolean {
        if (path.extension.lowercase(Locale.ROOT) == "wav") return false
        if (runCatching { Files.size(path) }.getOrDefault(Long.MAX_VALUE) < MIN_MUSIC_BYTES) return false
        val haystack = path.toString().lowercase(Locale.ROOT)
        return NON_MUSIC_MARKERS.none { it in haystack }
    }

    /** Folders and names that hold something other than music. */
    private val NON_MUSIC_MARKERS = listOf(
        "/ringtones/", "/notifications/", "/alarms/", "/ui/", "/recordings/", "/voice recorder/",
        "voice note", "voicenote", "recording", "ringtone", "notification", "alarm",
    )

    /**
     * The size below which a file cannot hold thirty seconds of music — thirty seconds of even a
     * 64 kbps stream is a quarter of a megabyte.
     */
    private const val MIN_MUSIC_BYTES = 240L * 1024

    internal fun songForFile(path: Path): Song = path.toSong(
        unknownArtist = DesktopStrings["unknown_artist", "Unknown artist"],
        sidecarCache = null,
    )

    internal const val KEY_FILTER_NON_MUSIC_AUDIO = "filter_non_music_audio"

    private fun Path.toSong(
        unknownArtist: String,
        sidecarCache: ConcurrentHashMap<Path, Optional<String>>?,
    ): Song {
        val absolutePath = toAbsolutePath().normalize()
        val attributes = runCatching {
            Files.readAttributes(absolutePath, BasicFileAttributes::class.java)
        }.getOrNull()
        val modified = attributes?.lastModifiedTime()?.toInstant()
        val added = attributes?.creationTime()?.toInstant() ?: modified ?: Instant.now()
        val identity = absolutePath.toString()
        val mtimeSec = modified?.epochSecond ?: 0L
        val sizeBytes = attributes?.size() ?: 0L

        val probed = DesktopLocalMetadata.probeCached(absolutePath, mtimeSec, sizeBytes)
        val parsed = DesktopLocalMetadata.parseFileName(nameWithoutExtension, unknownArtist)
        val title = probed.title?.takeIf(String::isNotBlank) ?: parsed.title
        val artist = probed.artist?.takeIf(String::isNotBlank) ?: parsed.artist
        val thumbnailUrl = probed.artworkPath
            ?.let { runCatching { Path.of(it).toUri().toString() }.getOrNull() }
            ?: resolveSidecarArtwork(absolutePath, sidecarCache)
        val resolvedQuality = DesktopLocalMetadata.resolveAudioQuality(probed, extension)
        return Song(
            videoId = "local:$identity",
            title = title,
            artist = artist,
            thumbnailUrl = thumbnailUrl,
            durationText = probed.durationText,
            albumName = probed.album?.takeIf(String::isNotBlank),
            localUri = absolutePath.toUri().toString(),
            localPath = absolutePath.toString(),
            localDateAddedSeconds = added.epochSecond,
            localDateModifiedSeconds = modified?.epochSecond,
            sourceQuality = resolvedQuality.sourceQuality,
            sourceHiRes = resolvedQuality.sourceHiRes,
            trackNumber = probed.trackNumber,
        )
    }

    private fun resolveSidecarArtwork(
        audioFile: Path,
        sidecarCache: ConcurrentHashMap<Path, Optional<String>>?,
    ): String? {
        val parent = audioFile.parent ?: return null
        if (sidecarCache == null) return DesktopLocalMetadata.findSidecarArtwork(audioFile)
        return sidecarCache.computeIfAbsent(parent) {
            Optional.ofNullable(DesktopLocalMetadata.findSidecarArtwork(audioFile))
        }.orElse(null)
    }
}

enum class DesktopLibrarySort {
    TITLE_ASC,
    TITLE_DESC,
    DATE_ADDED,
    DATE_MODIFIED,
}

enum class DesktopLibraryView {
    LIST,
    GRID,
}

fun List<Song>.sortedForDesktopLibrary(sort: DesktopLibrarySort): List<Song> = when (sort) {
    DesktopLibrarySort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, Song::title))
    DesktopLibrarySort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER, Song::title))
    DesktopLibrarySort.DATE_ADDED -> sortedWith(
        compareByDescending<Song> { it.localDateAddedSeconds ?: Long.MIN_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER, Song::title),
    )
    DesktopLibrarySort.DATE_MODIFIED -> sortedWith(
        compareByDescending<Song> { it.localDateModifiedSeconds ?: Long.MIN_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER, Song::title),
    )
}
