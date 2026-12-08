package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The download queue's bookkeeping.
 *
 * The transfer itself is not exercised — that reaches the network and writes to the listener's own
 * Music folder — so these pin the part that decides what is queued, in what order, and what a
 * cancel does to it.
 */
class DesktopDownloadQueueTest {

    private fun song(id: String) = Song(videoId = id, title = "Track $id", artist = "Artist", thumbnailUrl = "")

    @AfterTest
    fun tearDown() {
        DesktopDownloadQueue.cancelAll()
    }

    @Test
    fun `a track is queued once however many times it is asked for`() {
        DesktopDownloadQueue.enqueue(song("a"))
        DesktopDownloadQueue.enqueue(song("a"))
        assertEquals(1, DesktopDownloadQueue.active.value.count { it.key == "a" })
    }

    @Test
    fun `the queue keeps the order it was asked in`() {
        listOf("a", "b", "c").forEach { DesktopDownloadQueue.enqueue(song(it)) }
        val order = DesktopDownloadQueue.active.value.values
            .sortedBy(DesktopDownloadItem::sequence)
            .map { it.song.videoId }
        assertEquals(listOf("a", "b", "c"), order.take(3))
    }

    @Test
    fun `a cancelled track leaves the manager rather than sitting in it`() {
        DesktopDownloadQueue.enqueue(song("gone"))
        assertTrue("gone" in DesktopDownloadQueue.active.value)
        DesktopDownloadQueue.cancel("gone")
        assertFalse("gone" in DesktopDownloadQueue.active.value)
    }

    @Test
    fun `cancel all empties the queue`() {
        listOf("a", "b", "c").forEach { DesktopDownloadQueue.enqueue(song(it)) }
        DesktopDownloadQueue.cancelAll()
        assertTrue(DesktopDownloadQueue.active.value.isEmpty())
    }

    @Test
    fun `a blank id is not something that can be downloaded`() {
        DesktopDownloadQueue.enqueue(song(""))
        assertFalse("" in DesktopDownloadQueue.active.value)
    }

    @Test
    fun `the summary line says what the queue is doing`() {
        assertEquals("Nothing downloading", summary(total = 0, failed = 0, busy = false))
        assertEquals("1 track", summary(total = 1, failed = 0, busy = true))
        assertEquals("4 tracks", summary(total = 4, failed = 0, busy = true))
        assertEquals("1 download failed", summary(total = 1, failed = 1, busy = false))
        assertEquals("3 downloads failed", summary(total = 3, failed = 3, busy = false))
        // Still going, so the count is what matters rather than the failures behind it.
        assertEquals("5 tracks", summary(total = 5, failed = 1, busy = true))
    }

    @Test
    fun `four transfers run at once, matching Android`() {
        assertEquals(4, DesktopDownloadQueue.WORKERS)
    }

    @Test
    fun `deleting a download removes both explicit path and fallback file in local folder`() {
        val dir = java.nio.file.Files.createTempDirectory("bitchord-dl-del-test")
        try {
            val explicitFile = dir.resolve("Artist - Explicit Track.flac").apply {
                java.nio.file.Files.writeString(this, "audio")
            }
            val songWithPath = Song(
                videoId = "v1",
                title = "Explicit Track",
                artist = "Artist",
                thumbnailUrl = "",
                localPath = explicitFile.toString(),
                localUri = explicitFile.toUri().toString(),
            )
            assertTrue(DesktopDownloadManager.delete(songWithPath, dir))
            assertFalse(java.nio.file.Files.exists(explicitFile))

            val fallbackFile = dir.resolve("Raim Laode - Arti Hidup.flac").apply {
                java.nio.file.Files.writeString(this, "audio")
            }
            val songWithoutPath = Song(
                videoId = "v2",
                title = "Arti Hidup",
                artist = "Raim Laode",
                thumbnailUrl = "",
            )
            assertTrue(DesktopDownloadManager.delete(songWithoutPath, dir))
            assertFalse(java.nio.file.Files.exists(fallbackFile))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `verified removes deleted disk files from downloads list and watcher covers downloads folder`() {
        val dir = java.nio.file.Files.createTempDirectory("bitchord-sync-test")
        try {
            val presentFile = dir.resolve("Artist - Present.flac")
            val deletedFile = dir.resolve("Artist - Deleted.flac")
            java.nio.file.Files.write(presentFile, ByteArray(16) { 1 })
            java.nio.file.Files.write(deletedFile, ByteArray(16) { 2 })

            val presentSong = Song(
                videoId = "s-present",
                title = "Present",
                artist = "Artist",
                thumbnailUrl = "",
                localPath = presentFile.toString(),
                localUri = presentFile.toUri().toString(),
            )
            val deletedSong = Song(
                videoId = "s-deleted",
                title = "Deleted",
                artist = "Artist",
                thumbnailUrl = "",
                localPath = deletedFile.toString(),
                localUri = deletedFile.toUri().toString(),
            )

            assertEquals(2, DesktopDownloadManager.verified(listOf(presentSong, deletedSong)).size)

            java.nio.file.Files.deleteIfExists(deletedFile)
            val synced = DesktopDownloadManager.verified(listOf(presentSong, deletedSong))
            assertEquals(listOf("s-present"), synced.map(Song::videoId))

            val downloadRoot = DesktopDownloadManager.downloadDirectory().toAbsolutePath().normalize()
            assertTrue(DesktopLocalMusicWatcher.watchedDirectories().contains(downloadRoot))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `verification required pauses bulk items then auto-resumes and switches provider on post-verify failure`() =
        kotlinx.coroutines.runBlocking {
            val original = DesktopDownloadQueue.downloadExecutor
            val calls = java.util.concurrent.CopyOnWriteArrayList<DesktopDownloadItem>()
            val stage = java.util.concurrent.atomic.AtomicInteger(0)
            try {
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = { item, _ ->
                    calls += item
                    when {
                        stage.get() == 0 -> Result.failure(
                            DesktopVerificationRequiredException(
                                extId = "qobuz-web",
                                extName = "Qobuz",
                                authUrl = "https://example.com/verify",
                                message = "Qobuz verification required",
                            ),
                        )
                        stage.get() == 1 && item.preferredSourceId == "ext:qobuz-web" ->
                            Result.failure(IllegalStateException("Qobuz server temporarily unavailable"))
                        else -> Result.success(item.song.copy(localPath = "/tmp/ok.flac"))
                    }
                }

                val track = Song(videoId = "q-verify-1", title = "Bittersuite", artist = "Billie Eilish", thumbnailUrl = "")
                DesktopDownloadQueue.enqueue(
                    song = track,
                    quality = "LOSSLESS",
                    preferredSourceId = "ext:qobuz-web",
                )

                waitUntil {
                    DesktopDownloadQueue.active.value["q-verify-1"]?.state is DesktopDownloadState.PausedVerification
                }
                val paused = DesktopDownloadQueue.active.value["q-verify-1"]?.state as DesktopDownloadState.PausedVerification
                assertEquals("qobuz-web", paused.extId)

                // User finishes browser verification; post-verify call fails on qobuz-web -> queue automatically switches provider and succeeds.
                stage.set(1)
                DesktopDownloadQueue.resumePausedForExtension("qobuz-web")

                waitUntil {
                    DesktopDownloadQueue.active.value["q-verify-1"] == null && calls.size >= 3
                }
                val lastAttempt = calls.last()
                assertEquals(null, lastAttempt.preferredSourceId)
                assertTrue("ext:qobuz-web" in lastAttempt.excludedSourceIds)
            } finally {
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = original
            }
        }

    @Test
    fun `strict quality unavailability pauses for user confirmation and continues when confirmed`() =
        kotlinx.coroutines.runBlocking {
            val original = DesktopDownloadQueue.downloadExecutor
            try {
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = { item, _ ->
                    if (item.allowQualitySwitchOverride == true) {
                        Result.success(item.song.copy(localPath = "/tmp/fallback.m4a"))
                    } else {
                        Result.failure(
                            DesktopStrictQualityUnavailableException(
                                requestedQuality = "HI_RES_LOSSLESS",
                                message = "HI_RES_LOSSLESS unavailable",
                            ),
                        )
                    }
                }

                val track = Song(videoId = "q-strict-1", title = "Wildflower", artist = "Billie Eilish", thumbnailUrl = "")
                DesktopDownloadQueue.enqueue(song = track, quality = "HI_RES_LOSSLESS")

                waitUntil {
                    DesktopDownloadQueue.active.value["q-strict-1"]?.state is DesktopDownloadState.AwaitingQualityConfirmation
                }
                val awaiting = DesktopDownloadQueue.active.value["q-strict-1"]?.state
                    as DesktopDownloadState.AwaitingQualityConfirmation
                assertEquals("HI_RES_LOSSLESS", awaiting.requestedQuality)

                DesktopDownloadQueue.confirmQualitySwitch("q-strict-1")
                waitUntil {
                    DesktopDownloadQueue.active.value["q-strict-1"] == null
                }
            } finally {
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = original
            }
        }

    @Test
    fun `batch verification failure pauses queued siblings and switchProvider enables override`() =
        kotlinx.coroutines.runBlocking {
            val original = DesktopDownloadQueue.downloadExecutor
            try {
                DesktopDownloadQueue.cancelAll()
                val calls = java.util.concurrent.CopyOnWriteArrayList<DesktopDownloadItem>()
                val allowSwitch = java.util.concurrent.atomic.AtomicBoolean(false)
                DesktopDownloadQueue.downloadExecutor = { item, _ ->
                    calls += item
                    if (allowSwitch.get() && item.allowProviderSwitchOverride == true && "ext:qobuz-web" in item.excludedSourceIds) {
                        Result.success(item.song.copy(localPath = "/tmp/switched.flac"))
                    } else {
                        kotlinx.coroutines.delay(50L)
                        Result.failure(
                            DesktopVerificationRequiredException(
                                extId = "qobuz-web",
                                extName = "Qobuz",
                                authUrl = "",
                                message = "Qobuz verification required",
                            ),
                        )
                    }
                }

                val batch = (1..8).map { idx ->
                    Song(videoId = "batch-$idx", title = "Track $idx", artist = "Artist", thumbnailUrl = "")
                }
                DesktopDownloadQueue.enqueueAll(batch)

                waitUntil {
                    DesktopDownloadQueue.active.value.size == 8 &&
                        DesktopDownloadQueue.active.value.values.all { it.state is DesktopDownloadState.PausedVerification }
                }
                assertTrue(calls.size <= 4, "Expected sibling pending batch items to pause without spawning all 8, got ${calls.size}")

                allowSwitch.set(true)
                DesktopDownloadQueue.switchAllPausedForExtension("qobuz-web")
                waitUntil {
                    DesktopDownloadQueue.active.value.isEmpty()
                }
            } finally {
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = original
            }
        }

    private suspend fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            kotlinx.coroutines.delay(25L)
        }
        assertTrue(predicate(), "Condition did not become true within ${timeoutMs}ms")
    }

    @Test
    fun `download error formatter replaces raw JS runtime errors with friendly messages`() {
        val jsCrash = IllegalStateException("JS runtime error: TypeError: cannot read property 'url' of undefined")
        val jsMsg = DesktopDownloadErrorFormatter.format(jsCrash)
        assertFalse(jsMsg.contains("JS runtime", ignoreCase = true))
        assertFalse(jsMsg.contains("TypeError", ignoreCase = true))
        assertTrue(jsMsg.contains("extension", ignoreCase = true) || jsMsg.contains("ekstensi", ignoreCase = true))

        val jsNotFound = IllegalStateException("JS runtime error: not_found: Track unavailable on extension")
        val notFoundMsg = DesktopDownloadErrorFormatter.format(jsNotFound)
        assertFalse(notFoundMsg.contains("JS runtime", ignoreCase = true))
        assertTrue(notFoundMsg.contains("unavailable", ignoreCase = true) || notFoundMsg.contains("tidak tersedia", ignoreCase = true))

        val rateLimited = IllegalStateException("JS runtime error: network: HTTP 429 Too Many Requests")
        val rateMsg = DesktopDownloadErrorFormatter.format(rateLimited)
        assertTrue(rateMsg.contains("requests", ignoreCase = true) || rateMsg.contains("permintaan", ignoreCase = true))

        val diskFull = java.io.IOException("No space left on device")
        val diskMsg = DesktopDownloadErrorFormatter.format(diskFull)
        assertTrue(diskMsg.contains("storage", ignoreCase = true) || diskMsg.contains("penyimpanan", ignoreCase = true))

        val quota = DesktopAddonQuota(reason = "daily-tracks", retryAfterSeconds = 3600L, message = "limit")
        val quotaMsg = DesktopDownloadErrorFormatter.format(quota)
        assertTrue(quotaMsg.contains("00:00 WIB") || quotaMsg.contains("00.00 WIB"))
    }

    @Test
    fun `queue reports percentage progress and queue button reflects active percentage`() =
        kotlinx.coroutines.runBlocking {
            val original = DesktopDownloadQueue.downloadExecutor
            val proceed = java.util.concurrent.CountDownLatch(1)
            try {
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = { item, onProgress ->
                    onProgress(400_000L, 1_000_000L)
                    proceed.await(3, java.util.concurrent.TimeUnit.SECONDS)
                    Result.success(item.song.copy(localPath = "/tmp/prog.flac"))
                }

                DesktopDownloadQueue.enqueue(song("prog-1"))
                waitUntil {
                    val state = DesktopDownloadQueue.active.value["prog-1"]?.state
                    state is DesktopDownloadState.Running && state.fraction >= 0.39f
                }
                val running = DesktopDownloadQueue.active.value["prog-1"]?.state as DesktopDownloadState.Running
                assertEquals(0.4f, running.fraction, 0.01f)
                assertEquals(400_000L, running.downloadedBytes)
                assertTrue(downloadQueueButtonLabel(DesktopDownloadQueue.active.value).contains("40%"))
            } finally {
                proceed.countDown()
                DesktopDownloadQueue.cancelAll()
                DesktopDownloadQueue.downloadExecutor = original
            }
        }
}
