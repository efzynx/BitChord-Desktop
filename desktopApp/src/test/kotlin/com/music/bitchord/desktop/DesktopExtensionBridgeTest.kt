package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopExtensionBridgeTest {

    @Test
    fun byoExtensionReposStartEmptyAndDeduplicateUrls() {
        val persistence = DesktopPersistence()
        val before = persistence.extensionRepoUrls()
        try {
            persistence.saveExtensionRepoUrls(emptyList())
            assertTrue(persistence.extensionRepoUrls().isEmpty())

            assertTrue(persistence.addExtensionRepoUrl("https://Example.com/registry.json"))
            assertFalse(persistence.addExtensionRepoUrl("https://example.com/registry.json/"))
            assertEquals(1, persistence.extensionRepoUrls().size)

            persistence.removeExtensionRepoUrl("https://example.com/registry.json")
            assertTrue(persistence.extensionRepoUrls().isEmpty())
        } finally {
            persistence.saveExtensionRepoUrls(before)
        }
    }

    @Test
    fun nativeRustBridgeParsesRegistryAndInstallsAndUninstallsSflxWhenBuilt() {
        val bundled = DesktopExtensionBridge::class.java
            .getResource("/native/${System.mapLibraryName("bitchord_extensions")}") != null
        if (!bundled && !DesktopExtensionBridge.available) return
        assertTrue(DesktopExtensionBridge.available, "Bundled native Rust library failed to load via JNA")

        assertEquals("0.1.0", DesktopExtensionBridge.version())

        val parsed = DesktopExtensionBridge.parseRegistry(
            """{"version":1,"extensions":[{"id":"demo","download_url":"https://example.com/demo.sflx"}]}""",
        ).getOrThrow()
        assertEquals(1, parsed.extensions.size)
        assertEquals("demo", parsed.extensions.first().id)

        val tempDir = Files.createTempDirectory("bitchord-ext-test").toFile()
        try {
            val zipBytes = createZip(
                "manifest.json" to """{"name":"demo-ext","displayName":"Demo Ext","version":"1.0.0"}""",
                "index.js" to "registerExtension({});",
            )
            val sha256 = MessageDigest.getInstance("SHA-256")
                .digest(zipBytes)
                .joinToString("") { "%02x".format(it) }
            val sflxFile = File(tempDir, "demo.sflx").apply { writeBytes(zipBytes) }
            val installRoot = File(tempDir, "installed")

            val installed = DesktopExtensionBridge.installPackageFile(sflxFile, sha256, installRoot).getOrThrow()
            assertEquals("demo-ext", installed.id)
            assertEquals("Demo Ext", installed.displayName)
            assertEquals(sha256, installed.sha256)

            val listed = DesktopExtensionBridge.listInstalled(installRoot).getOrThrow()
            assertEquals(listOf("demo-ext"), listed.map { it.id })

            val badChecksum = DesktopExtensionBridge.installPackageFile(sflxFile, "0000", installRoot)
            assertTrue(badChecksum.isFailure)

            assertTrue(DesktopExtensionBridge.uninstall("demo-ext", installRoot).getOrThrow())
            assertTrue(DesktopExtensionBridge.listInstalled(installRoot).getOrThrow().isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun nativeRustBridgeExecutesQuickJsSearchAndHybridStreamResolution() {
        val bundled = DesktopExtensionBridge::class.java
            .getResource("/native/${System.mapLibraryName("bitchord_extensions")}") != null
        if (!bundled && !DesktopExtensionBridge.available) return
        assertTrue(DesktopExtensionBridge.available, "Bundled native Rust library failed to load via JNA")

        val tempDir = Files.createTempDirectory("bitchord-ext-js-test").toFile()
        try {
            val installRoot = File(tempDir, "installed")
            val workDir = File(tempDir, "work")
            val zipBytes = createZip(
                "manifest.json" to """{"name":"js-demo","displayName":"JS Demo","version":"1.0.0","permissions":{"network":["cdn.example.com"]}}""",
                "index.js" to """
                    var state = { endpoint: "" };
                    registerExtension({
                        initialize: function(settings) {
                            state.endpoint = (settings && settings.customEndpoint) || "";
                            return true;
                        },
                        customSearch: function(q, opts) {
                            return [{ id: "trk-9", name: "Song " + q, artists: "Tester", duration_ms: 200000, hires: true }];
                        },
                        download: function(trackId, quality, outPath) {
                            var url = (state.endpoint || "https://cdn.example.com") + "/stream/" + trackId + ".flac";
                            var dl = file.download(url, outPath, { headers: { "X-Api": "test" } });
                            return { success: dl.success, file_path: dl.path, bit_depth: 24, sample_rate: 96000, title: "Song" };
                        }
                    });
                """.trimIndent(),
            )
            val sflxFile = File(tempDir, "js-demo.sflx").apply { writeBytes(zipBytes) }
            val installed = DesktopExtensionBridge.installPackageFile(sflxFile, null, installRoot).getOrThrow()
            val extDir = File(installed.installPath)
            val settings = DesktopExtensionBridge.buildSettingsJson("http://127.0.0.1:8000", "secret")

            val tracks = DesktopExtensionBridge.searchTracks(extDir, settings, "Echo", "track", 5).getOrThrow()
            assertEquals(1, tracks.size)
            assertEquals("trk-9", tracks.first().id)
            assertEquals("Song Echo", tracks.first().name)

            val ref = DesktopExtensionSource.parseTrack(DesktopExtensionSource.trackKey("js-demo", "trk-9"))
            assertEquals("js-demo", ref?.extId)
            assertEquals("trk-9", ref?.trackId)

            val resolved = DesktopExtensionBridge.resolveAudio(
                extDir = extDir,
                settingsJson = settings,
                workDir = workDir,
                trackId = "trk-9",
                quality = "HI_RES_LOSSLESS",
                preferStream = true,
            ).getOrThrow()
            assertEquals("stream_url", resolved.mode)
            assertEquals("http://127.0.0.1:8000/stream/trk-9.flac", resolved.streamUrl)
            assertEquals("test", resolved.headers["X-Api"])
            assertEquals(24, resolved.bitDepth)
            assertEquals(96_000, resolved.sampleRate)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun signedSessionHandlesVerificationCallbackAndAuthenticatedFetchEndToEnd() {
        val bundled = DesktopExtensionBridge::class.java
            .getResource("/native/${System.mapLibraryName("bitchord_extensions")}") != null
        if (!bundled && !DesktopExtensionBridge.available) return
        assertTrue(DesktopExtensionBridge.available, "Bundled native Rust library failed to load via JNA")

        assertEquals("abc", DesktopExtensionAuth.extractGrantFromQuery("state=s1&grant=abc"))
        assertEquals("tok", DesktopExtensionAuth.extractGrantFromQuery("token=tok"))
        assertEquals("gr_999", DesktopExtensionAuth.extractGrantFromUrl("mornye://session-grant?state=s1&grant=gr_999"))
        assertEquals("gr_frag", DesktopExtensionAuth.extractGrantFromUrl("mornye://session-grant#grant=gr_frag"))
        assertFalse(DesktopExtensionAuth.submitManualGrant("not-a-grant"))

        val gateway = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val gwPort = gateway.address.port
        gateway.createContext("/bootstrap") { ex ->
            val body = """{"challenge_id":"ch-test"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        gateway.createContext("/session/exchange") { ex ->
            val reqBody = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            assertTrue(reqBody.contains("grant-ok-123"))
            val body = """{"session_id":"sid-1","session_secret":"sec-1","expires_at":"2099-01-01T00:00:00Z"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        gateway.createContext("/dl/track") { ex ->
            assertEquals("sid-1", ex.requestHeaders.getFirst("X-Zarz-Session"))
            assertTrue(!ex.requestHeaders.getFirst("X-Zarz-Signature").isNullOrBlank())
            val body = """{"url":"https://cdn.example.com/signed-full.flac"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        gateway.start()

        val tempDir = Files.createTempDirectory("bitchord-ext-signed-test").toFile()
        try {
            val installRoot = File(tempDir, "installed")
            val workDir = File(tempDir, "work")
            val zipBytes = createZip(
                "manifest.json" to """{
                    "name":"signed-demo",
                    "displayName":"Signed Demo",
                    "version":"1.0.0",
                    "signedSession":{
                        "namespace":"zarz-v2",
                        "baseUrl":"http://127.0.0.1:$gwPort",
                        "appVersion":"signed-demo@1.0",
                        "schemeLabel":"ZARZ-HMAC-V1",
                        "headerPrefix":"X-Zarz-"
                    },
                    "permissions":{"network":["127.0.0.1","cdn.example.com"]}
                }""".trimIndent(),
                "index.js" to """
                    registerExtension({
                        download: function(trackId, quality, outPath) {
                            var r = session.signedFetch("POST", "/dl/track", { id: trackId });
                            if (r && r.needsVerification) {
                                var err = new Error("VERIFY_REQUIRED");
                                return { success: false, error_type: "verification_required", error_message: err.message };
                            }
                            var payload = JSON.parse(r.body);
                            var dl = file.download(payload.url, outPath, {});
                            return { success: dl.success, file_path: dl.path, bit_depth: 16, sample_rate: 44100 };
                        }
                    });
                """.trimIndent(),
            )
            val sflxFile = File(tempDir, "signed-demo.sflx").apply { writeBytes(zipBytes) }
            val installed = DesktopExtensionBridge.installPackageFile(sflxFile, null, installRoot).getOrThrow()
            assertTrue(installed.hasSignedSession)
            val extDir = File(installed.installPath)

            // Unverified resolve returns verification_required with auth URL.
            val unauthed = DesktopExtensionBridge.resolveAudio(
                extDir = extDir,
                workDir = workDir,
                trackId = "55",
                preferStream = true,
            ).getOrThrow()
            assertEquals("verification_required", unauthed.mode)
            assertTrue(unauthed.verificationUrl.contains("id=ch-test"))

            // Simulate browser redirecting back to the loopback callback URL with grant.
            runBlocking {
                DesktopExtensionAuth.verifyInBrowser(
                    extId = "signed-demo",
                    extDir = extDir,
                    openUrl = { authUrl ->
                        val q = URI.create(authUrl).rawQuery.orEmpty()
                        val cbParam = q.split('&').first { it.startsWith("cb=") }.substringAfter("cb=")
                        val cbUrl = URLDecoder.decode(cbParam, StandardCharsets.UTF_8)
                        val sep = if (cbUrl.contains('?')) '&' else '?'
                        val conn = URI.create("$cbUrl${sep}grant=grant-ok-123").toURL().openConnection() as HttpURLConnection
                        assertEquals(200, conn.responseCode)
                        conn.disconnect()
                        true
                    },
                ).getOrThrow()
            }

            assertTrue(DesktopExtensionBridge.sessionStatus(extDir).getOrThrow().authenticated)

            // Authenticated resolve succeeds with signedFetch and captures the FLAC stream URL.
            val authed = DesktopExtensionBridge.resolveAudio(
                extDir = extDir,
                workDir = workDir,
                trackId = "55",
                preferStream = true,
            ).getOrThrow()
            assertEquals("stream_url", authed.mode)
            assertEquals("https://cdn.example.com/signed-full.flac", authed.streamUrl)

            // Clearing session resets authentication cleanly.
            assertTrue(DesktopExtensionBridge.sessionClear(extDir).getOrThrow())
            assertFalse(DesktopExtensionBridge.sessionStatus(extDir).getOrThrow().authenticated)
        } finally {
            gateway.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun streamPrimaryDefaultsTrueAndDownloadPickerProbesAndResolvesChosenExtension() {
        val bundled = DesktopExtensionBridge::class.java
            .getResource("/native/${System.mapLibraryName("bitchord_extensions")}") != null
        if (!bundled && !DesktopExtensionBridge.available) return
        assertTrue(DesktopExtensionBridge.available, "Bundled native Rust library failed to load via JNA")

        val persistence = DesktopPersistence()
        val prevPrimary = persistence.streamPrimaryYouTube()
        val tempDir = Files.createTempDirectory("bitchord-ext-picker-test").toFile()
        try {
            assertTrue(prevPrimary)
            persistence.setStreamPrimaryYouTube(false)
            assertFalse(persistence.streamPrimaryYouTube())
            persistence.setStreamPrimaryYouTube(true)
            assertTrue(persistence.streamPrimaryYouTube())

            val installRoot = File(tempDir, "installed")
            val workRoot = File(tempDir, "work")
            val zipBytes = createZip(
                "manifest.json" to """{"name":"qobuz-mock","displayName":"Qobuz Mock","version":"1.0.0","permissions":{"network":["cdn.example.com"]}}""",
                "index.js" to """
                    registerExtension({
                        customSearch: function(q, opts) {
                            return [{ id: "q-77", name: "Midnight Test", artists: "Tester", duration_ms: 200000, hires: true }];
                        },
                        download: function(trackId, quality, outPath) {
                            var dl = file.download("https://cdn.example.com/" + trackId + "-" + quality + ".flac", outPath, {});
                            return { success: dl.success, file_path: dl.path, bit_depth: 24, sample_rate: 96000 };
                        }
                    });
                """.trimIndent(),
            )
            val sflxFile = File(tempDir, "qobuz-mock.sflx").apply { writeBytes(zipBytes) }
            DesktopExtensionBridge.installPackageFile(sflxFile, null, installRoot).getOrThrow()

            DesktopExtensionBridge.installRootOverride = installRoot
            DesktopExtensionBridge.workRootOverride = workRoot

            val ytSong = Song(
                videoId = "dQw4w9WgXcQ",
                title = "Midnight Test",
                artist = "Tester",
                thumbnailUrl = "",
                durationText = "3:20",
            )
            val options = runBlocking { DesktopSourceRegistry.probeDownloadOptions(ytSong) }
            val extOption = options.firstOrNull { it.sourceId == "ext:qobuz-mock" }
            assertTrue(extOption != null, "Expected Qobuz Mock extension in download options")
            assertEquals("Qobuz Mock", extOption.platformName)
            assertTrue(extOption.formats.any { it.qualityKey == "HI_RES_LOSSLESS" })
            assertTrue(options.any { it.sourceId == "youtube" })

            val resolved = runBlocking {
                DesktopSourceRegistry.resolveForSource(extOption.matchedSong, extOption.sourceId, "HI_RES_LOSSLESS")
            }.getOrThrow()
            assertEquals("https://cdn.example.com/q-77-HI_RES_LOSSLESS.flac", resolved.url)
            assertEquals("ext:qobuz-mock", resolved.sourceId)

            DesktopDownloadQueue.enqueue(
                song = ytSong,
                quality = "HI_RES_LOSSLESS",
                preferredSourceId = extOption.sourceId,
                matchedSong = extOption.matchedSong,
            )
            val queued = DesktopDownloadQueue.active.value[ytSong.videoId]
            assertEquals("HI_RES_LOSSLESS", queued?.quality)
            assertEquals("ext:qobuz-mock", queued?.preferredSourceId)
            DesktopDownloadQueue.cancel(ytSong.videoId)
        } finally {
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            persistence.setStreamPrimaryYouTube(prevPrimary)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun unverifiedRequiresVerificationAndUnmatchedExtensionsHideInDownloadPicker() {
        val bundled = DesktopExtensionBridge::class.java
            .getResource("/native/${System.mapLibraryName("bitchord_extensions")}") != null
        if (!bundled && !DesktopExtensionBridge.available) return
        assertTrue(DesktopExtensionBridge.available, "Bundled native Rust library failed to load via JNA")

        val tempDir = Files.createTempDirectory("bitchord-ext-probe-state-test").toFile()
        try {
            val installRoot = File(tempDir, "installed")
            val workRoot = File(tempDir, "work")

            val qobuzVerifyZip = createZip(
                "manifest.json" to """
                    {
                        "name": "qobuz-verify",
                        "displayName": "Qobuz",
                        "version": "1.2.28",
                        "signedSession": {
                            "namespace": "test-ns",
                            "baseUrl": "https://127.0.0.1:9/v2"
                        }
                    }
                """.trimIndent(),
                "index.js" to """
                    registerExtension({
                        customSearch: function(q) {
                            throw new Error("VERIFY_REQUIRED");
                        }
                    });
                """.trimIndent(),
            )
            val tidalEmptyZip = createZip(
                "manifest.json" to """{"name":"tidal-empty","displayName":"Tidal","version":"1.2.18"}""",
                "index.js" to """
                    registerExtension({
                        customSearch: function(q) {
                            return [];
                        }
                    });
                """.trimIndent(),
            )
            DesktopExtensionBridge.installPackageFile(
                File(tempDir, "qobuz-verify.sflx").apply { writeBytes(qobuzVerifyZip) },
                null,
                installRoot,
            ).getOrThrow()
            DesktopExtensionBridge.installPackageFile(
                File(tempDir, "tidal-empty.sflx").apply { writeBytes(tidalEmptyZip) },
                null,
                installRoot,
            ).getOrThrow()

            DesktopExtensionBridge.installRootOverride = installRoot
            DesktopExtensionBridge.workRootOverride = workRoot

            val song = Song(
                videoId = "dQw4w9WgXcQ",
                title = "BIRDS OF A FEATHER",
                artist = "Billie Eilish",
                thumbnailUrl = "",
                durationText = "3:30",
            )
            val options = runBlocking { DesktopSourceRegistry.probeDownloadOptions(song) }
            val qobuz = options.firstOrNull { it.sourceId == "ext:qobuz-verify" }
            val tidal = options.firstOrNull { it.sourceId == "ext:tidal-empty" }

            assertTrue(qobuz != null, "Expected unverified Qobuz extension to prompt for verification without download formats")
            assertTrue(qobuz.needsVerification)
            assertTrue(qobuz.formats.isEmpty())

            assertTrue(tidal == null, "Expected unmatched extension to stay hidden so only available platforms show")
            assertTrue(options.any { it.sourceId == "youtube" })

            // Downloading directly from an unverified signed-session extension fails with verification exception.
            val blocked = runBlocking {
                DesktopExtensionSource.stream(
                    DesktopExtensionBridge.listInstalled(installRoot).getOrThrow().first { it.id == "qobuz-verify" },
                    song,
                    interactiveVerify = false,
                )
            }
            assertTrue(blocked.isFailure)
            assertTrue(blocked.exceptionOrNull() is DesktopVerificationRequiredException)
        } finally {
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun strictAutoSwitchForwardsAllowFallbackFalseAndFailsOverBetweenInstalledExtensions() {
        val lib = DesktopExtensionBridge::class.java
            .getResourceAsStream("/native/libbitchord_extensions.so")
            ?.use { true } == true ||
            DesktopExtensionBridge::class.java
                .getResourceAsStream("/native/bitchord_extensions.dll")
                ?.use { true } == true
        if (!lib || !DesktopExtensionBridge.available) return

        val tempDir = Files.createTempDirectory("bitchord-ext-failover-test").toFile()
        val installRoot = File(tempDir, "install")
        val workRoot = File(tempDir, "work")
        val persistence = DesktopPersistence()
        val savedAudioQuality = persistence.audioQuality()
        val savedAutoSwitch = persistence.downloadAutoSwitch()
        DesktopExtensionBridge.installRootOverride = installRoot
        DesktopExtensionBridge.workRootOverride = workRoot
        try {
            val outAudio = File(tempDir, "tidal-bittersuite.flac").apply {
                writeBytes(ByteArray(24) { 7 })
            }

            // Primary extension (Qobuz) fails with unavailable error.
            val qobuzZip = createZip(
                "manifest.json" to """
                    {
                      "name": "qobuz-fail",
                      "displayName": "Qobuz Fail",
                      "version": "1.0.0",
                      "type": ["metadata_provider", "download_provider"]
                    }
                """.trimIndent(),
                "index.js" to """
                    registerExtension({
                      searchTracks: function(query, limit) {
                        return [{ id: "q-1", name: "BITTERSUITE", artists: "Billie Eilish", album_name: "HIT ME HARD AND SOFT", duration_ms: 298000 }];
                      },
                      download: function(trackId, quality, outPath, onProgress, opts) {
                        return { success: false, error_type: "not_found", error_message: "Quality unavailable: allowFallback=" + String(opts && opts.allowFallback) };
                      }
                    });
                """.trimIndent(),
            )
            // Secondary extension (Tidal) fulfills exact LOSSLESS quality when Qobuz fails.
            val tidalZip = createZip(
                "manifest.json" to """
                    {
                      "name": "tidal-ok",
                      "displayName": "Tidal Fallback",
                      "version": "1.0.0",
                      "type": ["metadata_provider", "download_provider"]
                    }
                """.trimIndent(),
                "index.js" to """
                    registerExtension({
                      searchTracks: function(query, limit) {
                        return [{ id: "t-1", name: "BITTERSUITE", artists: "Billie Eilish", album_name: "HIT ME HARD AND SOFT", duration_ms: 298000 }];
                      },
                      download: function(trackId, quality, outPath, onProgress, opts) {
                        return {
                          success: true,
                          file_path: "${outAudio.absolutePath.replace("\\", "\\\\")}",
                          output_extension: "flac",
                          audio_codec: "flac",
                          bit_depth: 16,
                          sample_rate: 44100
                        };
                      }
                    });
                """.trimIndent(),
            )
            val qPkg = File(tempDir, "qobuz-fail.sflx").apply { writeBytes(qobuzZip) }
            val tPkg = File(tempDir, "tidal-ok.sflx").apply { writeBytes(tidalZip) }
            DesktopExtensionBridge.installPackageFile(qPkg, installRoot = installRoot).getOrThrow()
            DesktopExtensionBridge.installPackageFile(tPkg, installRoot = installRoot).getOrThrow()
            persistence.setExtensionEnabled("qobuz-fail", true)
            persistence.setExtensionEnabled("tidal-ok", true)
            persistence.saveAudioQuality(DesktopAudioQuality.LOSSLESS)

            val song = Song(
                videoId = "yt-bitter",
                title = "BITTERSUITE",
                artist = "Billie Eilish",
                albumName = "HIT ME HARD AND SOFT",
                thumbnailUrl = "",
                durationText = "4:58",
            )
            val failedOver = runBlocking {
                DesktopSourceRegistry.resolveForDownload(
                    song = song,
                    quality = "LOSSLESS",
                    preferredSourceId = "ext:qobuz-fail",
                    allowAutoSwitch = false,
                )
            }
            assertTrue(failedOver.isSuccess, "Expected cross-extension lossless failover even with autoSwitch=false")
            assertEquals("ext:tidal-ok", failedOver.getOrThrow().sourceId)

            // When provider switching is OFF and a provider is pinned, failover to other extensions does NOT happen.
            val pinnedProviderOnly = runBlocking {
                DesktopSourceRegistry.resolveForDownload(
                    song = song,
                    quality = "LOSSLESS",
                    preferredSourceId = "ext:qobuz-fail",
                    allowAutoSwitch = false,
                    allowProviderSwitch = false,
                )
            }
            assertTrue(pinnedProviderOnly.exceptionOrNull() is DesktopStrictQualityUnavailableException)

            // When all lossless extensions are excluded and autoSwitch is OFF, strict exception is raised.
            val strictUnavailable = runBlocking {
                DesktopSourceRegistry.resolveForDownload(
                    song = song,
                    quality = "HI_RES_LOSSLESS",
                    preferredSourceId = "ext:qobuz-fail",
                    allowAutoSwitch = false,
                    excludedSourceIds = setOf("ext:tidal-ok"),
                )
            }
            assertTrue(strictUnavailable.exceptionOrNull() is DesktopStrictQualityUnavailableException)

            // AUTO quality resolves Lossless via peer extension (or steps down automatically if Lossless is unavailable).
            val autoResolved = runBlocking {
                DesktopSourceRegistry.resolveForDownload(
                    song = song,
                    quality = "AUTO",
                    preferredSourceId = "ext:qobuz-fail",
                    allowAutoSwitch = false,
                    allowProviderSwitch = true,
                )
            }
            assertTrue(autoResolved.isSuccess)
            assertEquals("ext:tidal-ok", autoResolved.getOrThrow().sourceId)
        } finally {
            persistence.saveAudioQuality(savedAudioQuality)
            persistence.saveDownloadAutoSwitch(savedAutoSwitch)
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `dynamic manifest settings qualityOptions actions and metadata-only filtering work through JNA`() {
        val libPath = File("native/extensions/target/release/libbitchord_extensions.so")
            .takeIf { it.isFile }
            ?: File("desktopApp/native/extensions/target/release/libbitchord_extensions.so")
                .takeIf { it.isFile }
        if (libPath != null) {
            System.setProperty("bitchord.extensions.lib", libPath.absolutePath)
        }
        if (!DesktopExtensionBridge.available) return

        val tempDir = Files.createTempDirectory("bitchord-ext-p4-test").toFile()
        val persistence = DesktopPersistence()
        val savedAudioQuality = persistence.audioQuality()
        try {
            val installRoot = File(tempDir, "installed").apply { mkdirs() }
            val workRoot = File(tempDir, "work").apply { mkdirs() }
            DesktopExtensionBridge.installRootOverride = installRoot
            DesktopExtensionBridge.workRootOverride = workRoot

            val customDlZip = createZip(
                "manifest.json" to """
                {
                  "id": "jellyfin-test",
                  "name": "jellyfin-test",
                  "displayName": "Jellyfin Test",
                  "version": "1.0.0",
                  "type": ["download_provider"],
                  "capabilities": ["preparedContext@1", "dynamicSettings@1"],
                  "qualityOptions": [
                    { "id": "ORIGINAL", "label": "Original", "description": "Direct stream" },
                    { "id": "OPUS_128", "label": "Opus 128", "description": "128 kbps Opus" }
                  ],
                  "settings": [
                    { "key": "serverUrl", "label": "Server URL", "type": "string", "default": "http://127.0.0.1:8096" },
                    { "key": "apiKey", "label": "API Key", "type": "secret" },
                    { "key": "testBtn", "label": "Test Connection", "type": "test_button", "action": "testConnection" }
                  ],
                  "permissions": { "network": ["cdn.example.com"] }
                }
                """.trimIndent(),
                "index.js" to """
                var activeSettings = {};
                registerExtension({
                  initialize: function(settings) {
                    activeSettings = settings || {};
                    if (activeSettings.apiKey) credentials.set('token', activeSettings.apiKey);
                    return true;
                  },
                  testConnection: function() {
                    return {
                      ok: activeSettings.serverUrl === 'http://127.0.0.1:8096' && credentials.get('token') === 'sec-xyz',
                      message: 'OK from ' + activeSettings.serverUrl
                    };
                  },
                  customSearch: function(q) {
                    return [{
                      id: 'jellyfin-test:track-7',
                      name: q,
                      artists: 'Artist',
                      album_name: 'Album',
                      duration_ms: 195000,
                      item_type: 'track'
                    }];
                  },
                  download: function(trackId, quality, outPath) {
                    var ext = (quality === 'OPUS_128') ? 'opus' : 'flac';
                    var codec = (quality === 'OPUS_128') ? 'opus' : 'flac';
                    var url = 'https://cdn.example.com/' + trackId + '/' + quality + '.' + ext;
                    var dl = file.downloadTransfer({ url: url, outputPath: outPath, headers: { 'X-Token': credentials.get('token') } });
                    return { success: dl.success, file_path: dl.path, actual_extension: ext, audio_codec: codec };
                  }
                });
                """.trimIndent(),
            )

            val metaOnlyZip = createZip(
                "manifest.json" to """
                {
                  "id": "apple-music-meta",
                  "displayName": "Apple Music",
                  "version": "1.0.0",
                  "type": ["metadata_provider", "lyrics_provider"]
                }
                """.trimIndent(),
                "index.js" to "registerExtension({});",
            )

            val installed = DesktopExtensionBridge.installPackageFile(
                File(tempDir, "jellyfin-test.sflx").apply { writeBytes(customDlZip) },
                installRoot = installRoot,
            ).getOrThrow()
            DesktopExtensionBridge.installPackageFile(
                File(tempDir, "apple-music-meta.sflx").apply { writeBytes(metaOnlyZip) },
                installRoot = installRoot,
            ).getOrThrow()

            assertEquals(listOf("download_provider"), installed.extTypes)
            assertEquals(3, installed.settingsSchema.size)
            assertEquals(2, installed.qualityOptions.size)
            assertEquals("ORIGINAL", installed.qualityOptions[0].id)

            persistence.setExtensionEnabled("jellyfin-test", true)
            persistence.setExtensionEnabled("apple-music-meta", true)
            persistence.saveExtensionSettingsMap(
                "jellyfin-test",
                mapOf("serverUrl" to "http://127.0.0.1:8096", "apiKey" to "sec-xyz"),
            )

            val actionRes = DesktopExtensionBridge.runAction(
                extDir = File(installed.installPath),
                settingsJson = persistence.extensionSettingsJson("jellyfin-test"),
                actionName = "testConnection",
                settingKey = "testBtn",
            ).getOrThrow()
            assertTrue(actionRes.ok, actionRes.message)
            assertTrue(actionRes.message.contains("127.0.0.1:8096"))

            // Metadata-only extension must NOT appear in download provider snapshot.
            val providers = DesktopSourceRegistry.downloadProvidersSnapshot()
            assertTrue(providers.any { it.sourceId == "ext:jellyfin-test" })
            assertTrue(providers.none { it.sourceId == "ext:apple-music-meta" })

            // Custom qualityOptions must populate DownloadPickerDialog options cleanly and resolve with OPUS container.
            val probeSong = Song(
                videoId = "yt-meta-1",
                title = "Birds",
                artist = "Artist",
                durationText = "3:15",
                thumbnailUrl = "",
            )
            val options = runBlocking { DesktopSourceRegistry.probeDownloadOptions(probeSong) }
            val jfOpt = options.first { it.sourceId == "ext:jellyfin-test" }
            assertEquals(listOf("ORIGINAL", "OPUS_128"), jfOpt.formats.map { it.qualityKey })

            val resolvedOpus = runBlocking {
                DesktopSourceRegistry.resolveForSource(jfOpt.matchedSong, jfOpt.sourceId, "OPUS_128")
            }.getOrThrow()
            assertEquals("OPUS", resolvedOpus.format.container)
            assertEquals("opus", resolvedOpus.format.codec)
            assertEquals("https://cdn.example.com/jellyfin-test:track-7/OPUS_128.opus", resolvedOpus.url)
        } finally {
            persistence.saveAudioQuality(savedAudioQuality)
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `download picker filters out unavailable songs via checkAvailability and unsupported Atmos formats`() {
        val libPath = File("native/extensions/target/release/libbitchord_extensions.so")
            .takeIf { it.isFile }
            ?: File("desktopApp/native/extensions/target/release/libbitchord_extensions.so")
                .takeIf { it.isFile }
        if (libPath != null) {
            System.setProperty("bitchord.extensions.lib", libPath.absolutePath)
        }
        if (!DesktopExtensionBridge.available) return

        val tempDir = Files.createTempDirectory("bitchord-ext-strict-probe").toFile()
        try {
            val installRoot = File(tempDir, "installed").apply { mkdirs() }
            val workRoot = File(tempDir, "work").apply { mkdirs() }
            DesktopExtensionBridge.installRootOverride = installRoot
            DesktopExtensionBridge.workRootOverride = workRoot

            val appleMockZip = createZip(
                "manifest.json" to """
                {
                  "id": "apple-mock",
                  "displayName": "Apple Mock",
                  "version": "1.0.0",
                  "type": ["metadata_provider", "download_provider"],
                  "qualityOptions": [
                    { "id": "ALAC_LOSSLESS", "label": "ALAC Lossless" },
                    { "id": "DOLBY_ATMOS", "label": "Dolby Atmos" },
                    { "id": "DOLBY_DIGITAL", "label": "Dolby Digital" },
                    { "id": "AAC_256", "label": "AAC 256" }
                  ]
                }
                """.trimIndent(),
                "index.js" to """
                registerExtension({
                  customSearch: function(q) {
                    var ql = String(q || '').toLowerCase();
                    if (ql.indexOf('missing') >= 0) {
                      return [{ id: 'gone-1', name: 'Missing Song', artists: 'Artist', duration_ms: 180000 }];
                    }
                    if (ql.indexOf('numb') >= 0) {
                      return [{ id: 'numb-1', name: 'Numb', artists: 'Linkin Park', duration_ms: 185000, audio_quality: '16-bit', audio_modes: '' }];
                    }
                    return [{ id: 'birds-1', name: 'BIRDS OF A FEATHER', artists: 'Billie Eilish', duration_ms: 210000, audio_quality: '24-bit', audio_modes: 'DOLBY_ATMOS' }];
                  },
                  checkAvailability: function(isrc, name, artists, opts) {
                    if (opts && opts.track && opts.track.id === 'gone-1') {
                      return { available: false, reason: 'Unavailable in storefront' };
                    }
                    return { available: true, track_id: String((opts && opts.track && opts.track.id) || '') };
                  }
                });
                """.trimIndent(),
            )
            DesktopExtensionBridge.installPackageFile(
                File(tempDir, "apple-mock.sflx").apply { writeBytes(appleMockZip) },
                installRoot = installRoot,
            ).getOrThrow()
            DesktopPersistence().setExtensionEnabled("apple-mock", true)

            // Numb (no Atmos mode): DOLBY_ATMOS and DOLBY_DIGITAL must be excluded.
            val numbOptions = runBlocking {
                DesktopSourceRegistry.probeDownloadOptions(
                    Song(videoId = "yt-numb", title = "Numb", artist = "Linkin Park", durationText = "3:05", thumbnailUrl = ""),
                )
            }
            val numbAm = numbOptions.first { it.sourceId == "ext:apple-mock" }
            assertEquals(listOf("ALAC_LOSSLESS", "AAC_256"), numbAm.formats.map { it.qualityKey })

            // BIRDS OF A FEATHER (has DOLBY_ATMOS mode): DOLBY_ATMOS and DOLBY_DIGITAL stay available.
            val birdsOptions = runBlocking {
                DesktopSourceRegistry.probeDownloadOptions(
                    Song(videoId = "yt-birds", title = "BIRDS OF A FEATHER", artist = "Billie Eilish", durationText = "3:30", thumbnailUrl = ""),
                )
            }
            val birdsAm = birdsOptions.first { it.sourceId == "ext:apple-mock" }
            assertTrue("DOLBY_ATMOS" in birdsAm.formats.map { it.qualityKey })

            // Missing Song rejected by checkAvailability must not show up as available.
            val missingOptions = runBlocking {
                DesktopSourceRegistry.probeDownloadOptions(
                    Song(videoId = "yt-missing", title = "Missing Song", artist = "Artist", durationText = "3:00", thumbnailUrl = ""),
                )
            }
            assertTrue(missingOptions.none { it.sourceId == "ext:apple-mock" })

            // Apple Music marks ALAC_LOSSLESS as unsupported in BitChord Desktop with a clear warning.
            val appleMusicZip = createZip(
                "manifest.json" to """
                {
                  "id": "apple-music",
                  "displayName": "Apple Music",
                  "version": "1.0.0",
                  "type": ["metadata_provider", "download_provider"],
                  "qualityOptions": [
                    { "id": "ALAC_LOSSLESS", "label": "ALAC Lossless (Alpha)" },
                    { "id": "AAC_256", "label": "AAC 256 kbps" }
                  ]
                }
                """.trimIndent(),
                "index.js" to """
                registerExtension({
                  customSearch: function(q) {
                    return [{ id: 'numb-am', name: 'Numb', artists: 'Linkin Park', duration_ms: 185000, audio_quality: '16-bit', audio_modes: '' }];
                  },
                  checkAvailability: function(isrc, name, artists, opts) {
                    return { available: true, track_id: 'numb-am' };
                  }
                });
                """.trimIndent(),
            )
            DesktopExtensionBridge.installPackageFile(
                File(tempDir, "apple-music.sflx").apply { writeBytes(appleMusicZip) },
                installRoot = installRoot,
            ).getOrThrow()
            val prevAppleEnabled = DesktopPersistence().extensionEnabled("apple-music")
            try {
                DesktopPersistence().setExtensionEnabled("apple-music", true)
                val appleMusicOpt = runBlocking {
                    DesktopSourceRegistry.probeDownloadOptions(
                        Song(videoId = "yt-numb", title = "Numb", artist = "Linkin Park", durationText = "3:05", thumbnailUrl = ""),
                    )
                }.first { it.sourceId == "ext:apple-music" }
                val alacOpt = appleMusicOpt.formats.first { it.qualityKey == "ALAC_LOSSLESS" }
                val aacOpt = appleMusicOpt.formats.first { it.qualityKey == "AAC_256" }
                assertFalse(alacOpt.supported)
                assertTrue(!alacOpt.warningNote.isNullOrBlank())
                assertTrue(aacOpt.supported)
            } finally {
                DesktopPersistence().setExtensionEnabled("apple-music", prevAppleEnabled)
            }
        } finally {
            DesktopPersistence().setExtensionEnabled("apple-mock", false)
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `integration extension supports catalog search home feed url handler lyrics and audio pipeline fallback`() {
        val libPath = File("native/extensions/target/release/libbitchord_extensions.so")
            .takeIf { it.isFile }
            ?: File("desktopApp/native/extensions/target/release/libbitchord_extensions.so")
                .takeIf { it.isFile }
        if (libPath != null) {
            System.setProperty("bitchord.extensions.lib", libPath.absolutePath)
        }
        if (!DesktopExtensionBridge.available) return

        val tempDir = Files.createTempDirectory("bitchord-ext-phase5").toFile()
        val persistence = DesktopPersistence()
        val savedOrder = persistence.string(DesktopLyricsClient.KEY_LYRICS_ORDER, "")
        val savedEnabledLyrics = persistence.string(DesktopLyricsClient.KEY_LYRICS_SOURCES, "")
        val savedSeenLyrics = persistence.string(DesktopLyricsClient.KEY_LYRICS_SOURCES_SEEN, "")
        try {
            val installRoot = File(tempDir, "installed").apply { mkdirs() }
            val workRoot = File(tempDir, "work").apply { mkdirs() }
            DesktopExtensionBridge.installRootOverride = installRoot
            DesktopExtensionBridge.workRootOverride = workRoot

            val spotifyMockZip = createZip(
                "manifest.json" to """
                {
                  "id": "spotify-mock",
                  "displayName": "Spotify Mock",
                  "version": "1.0.0",
                  "type": ["metadata_provider", "lyrics_provider"],
                  "capabilities": { "homeFeed": true },
                  "urlHandler": { "enabled": true, "patterns": ["open.spotify.mock"] },
                  "searchBehavior": {
                    "enabled": true,
                    "filters": [{ "id": "tracks", "label": "Songs" }, { "id": "albums", "label": "Albums" }]
                  }
                }
                """.trimIndent(),
                "index.js" to """
                registerExtension({
                  customSearch: function(q, opts) {
                    return [
                      { id: 'sp-tr-1', item_type: 'track', name: 'Neon Skyline', artists: 'Night Runner', album_name: 'Afterhours', duration_ms: 205000, isrc: 'US9990001' },
                      { id: 'sp-alb-1', item_type: 'album', name: 'Afterhours', artists: 'Night Runner', total_tracks: 8, album_type: 'album', release_date: '2025-02-14' },
                      { id: 'sp-art-1', item_type: 'artist', name: 'Night Runner', image_url: 'https://cdn.example.com/art.jpg' },
                      { id: 'sp-pl-1', item_type: 'playlist', name: 'Synth Drive', owner: 'Curator' }
                    ];
                  },
                  getHomeFeed: function() {
                    return {
                      success: true,
                      sections: [{
                        uri: 'featured',
                        title: 'Spotify Featured',
                        layout: 'shelf',
                        items: [{ id: 'sp-alb-1', type: 'album', name: 'Afterhours', artists: 'Night Runner', cover_url: 'https://cdn.example.com/alb.jpg' }]
                      }]
                    };
                  },
                  getAlbum: function(id) {
                    return {
                      id: id,
                      name: 'Afterhours',
                      artists: 'Night Runner',
                      total_tracks: 1,
                      tracks: [{ id: 'sp-tr-1', name: 'Neon Skyline', artists: 'Night Runner', album_name: 'Afterhours', duration_ms: 205000, track_number: 1 }]
                    };
                  },
                  getArtist: function(id) {
                    return {
                      id: id,
                      name: 'Night Runner',
                      albums: [{ id: 'sp-alb-1', name: 'Afterhours', album_type: 'album', release_date: '2025-02-14' }],
                      top_tracks: [{ id: 'sp-tr-1', name: 'Neon Skyline', artists: 'Night Runner', duration_ms: 205000 }]
                    };
                  },
                  getPlaylist: function(id) {
                    return {
                      id: id,
                      name: 'Synth Drive',
                      owner: 'Curator',
                      tracks: [{ id: 'sp-tr-1', name: 'Neon Skyline', artists: 'Night Runner', duration_ms: 205000 }]
                    };
                  },
                  handleUrl: function(url) {
                    return {
                      success: true,
                      type: 'album',
                      album: { id: 'sp-alb-1', name: 'Afterhours', artists: 'Night Runner' },
                      tracks: [{ id: 'sp-tr-1', name: 'Neon Skyline', artists: 'Night Runner', duration_ms: 205000 }]
                    };
                  },
                  fetchLyrics: function(trackName, artistName) {
                    return {
                      syncType: 'LINE_SYNCED',
                      provider: 'Spotify Mock',
                      lines: [
                        { startTimeMs: 1200, endTimeMs: 3600, words: '<00:01.20>Neon <00:02.40>skyline<00:03.60>' }
                      ]
                    };
                  }
                });
                """.trimIndent(),
            )

            // Download-capable mock that fulfills metadata-only tracks via BitChord's resolution pipeline.
            val losslessDlZip = createZip(
                "manifest.json" to """
                {
                  "id": "flac-dl-mock",
                  "displayName": "FLAC DL Mock",
                  "version": "1.0.0",
                  "type": ["download_provider"],
                  "permissions": { "network": ["cdn.example.com"] },
                  "qualityOptions": [{ "id": "LOSSLESS", "label": "FLAC 16-Bit" }]
                }
                """.trimIndent(),
                "index.js" to """
                registerExtension({
                  customSearch: function(q) {
                    return [{ id: 'dl-1', name: 'Neon Skyline', artists: 'Night Runner', album_name: 'Afterhours', duration_ms: 205000, isrc: 'US9990001' }];
                  },
                  download: function(trackId, quality, outPath) {
                    var dl = file.download('https://cdn.example.com/audio/' + trackId + '.flac', outPath, {});
                    return { success: dl.success, file_path: dl.path, bit_depth: 16, sample_rate: 44100 };
                  }
                });
                """.trimIndent(),
            )

            val spotifyExt = DesktopExtensionBridge.installPackageFile(
                File(tempDir, "spotify-mock.sflx").apply { writeBytes(spotifyMockZip) },
                installRoot = installRoot,
            ).getOrThrow()
            DesktopExtensionBridge.installPackageFile(
                File(tempDir, "flac-dl-mock.sflx").apply { writeBytes(losslessDlZip) },
                installRoot = installRoot,
            ).getOrThrow()
            persistence.setExtensionEnabled("spotify-mock", true)
            persistence.setExtensionEnabled("flac-dl-mock", true)

            assertTrue(spotifyExt.searchEnabled)
            assertEquals(listOf("tracks", "albums"), spotifyExt.searchFilters)
            assertEquals(listOf("open.spotify.mock"), spotifyExt.urlHandlerPatterns)

            // 1. Search catalog returns Track, Album, Artist, Playlist
            val catalogHits = runBlocking {
                DesktopExtensionSource.searchCatalog(spotifyExt, "Neon", SearchFilter.ALL)
            }.getOrThrow()
            assertEquals(4, catalogHits.size)
            val hitSong = (catalogHits[0] as SearchResult.Track).song
            assertEquals("ext:spotify-mock::sp-tr-1", hitSong.videoId)
            val hitAlbum = (catalogHits[1] as SearchResult.Browse).item
            assertEquals(BrowseType.ALBUM, hitAlbum.type)
            assertTrue(hitAlbum.browseId.startsWith("ext-album:spotify-mock::"))
            val hitArtist = (catalogHits[2] as SearchResult.Browse).item
            assertEquals(BrowseType.ARTIST, hitArtist.type)
            val hitPlaylist = (catalogHits[3] as SearchResult.Browse).item
            assertEquals(BrowseType.PLAYLIST, hitPlaylist.type)

            // 2. Home feed, album, artist, playlist & URL handler
            val shelves = runBlocking { DesktopExtensionSource.fetchHomeShelves(installRoot) }
            assertEquals(1, shelves.size)
            assertEquals("Spotify Featured", shelves[0].title)

            val albumPage = runBlocking {
                DesktopExtensionSource.loadCollection(
                    DesktopExtensionSource.parseBrowseId(hitAlbum.browseId)!!,
                    installRoot,
                )
            }.getOrThrow()
            assertEquals("Afterhours", albumPage.title)
            assertEquals(1, albumPage.songs.size)

            val artistPage = runBlocking {
                DesktopExtensionSource.loadArtistPage(
                    DesktopExtensionSource.parseBrowseId(hitArtist.browseId)!!,
                    installRoot,
                )
            }.getOrThrow()
            assertEquals("Night Runner", artistPage.name)
            assertEquals(1, artistPage.sections.first().items.size)

            val urlOutcome = runBlocking {
                DesktopExtensionSource.tryHandleUrl("https://open.spotify.mock/album/sp-alb-1", installRoot)
            } as DesktopExtensionSource.ExtensionUrlOutcome.Collection
            assertEquals("Afterhours", urlOutcome.collection.title)

            // 3. Metadata-only track resolves playback & download cleanly via BitChord pipeline
            val resolvedStream = runBlocking {
                DesktopSourceRegistry.resolve(hitSong, "LOSSLESS", forDownload = true)
            }.getOrThrow()
            assertEquals("ext:flac-dl-mock", resolvedStream.sourceId)
            assertEquals("https://cdn.example.com/audio/dl-1.flac", resolvedStream.url)

            val downloadOpts = runBlocking { DesktopSourceRegistry.probeDownloadOptions(hitSong) }
            assertTrue(downloadOpts.any { it.sourceId == "ext:flac-dl-mock" })

            // 4. Lyrics provider registration & word-synced LRC parsing
            val extSourceName = DesktopLyricsClient.extensionSourceName(spotifyExt)
            assertTrue(DesktopLyricsClient.allSources().any { it.name == extSourceName })
            val lyricLines = runBlocking {
                DesktopExtensionSource.fetchLyrics(spotifyExt, hitSong, 205_000L)
            }!!
            assertTrue(lyricLines.any { it.isWordSynced && it.text.contains("Neon") })
        } finally {
            persistence.setExtensionEnabled("spotify-mock", false)
            persistence.setExtensionEnabled("flac-dl-mock", false)
            persistence.saveString(DesktopLyricsClient.KEY_LYRICS_ORDER, savedOrder)
            persistence.saveString(DesktopLyricsClient.KEY_LYRICS_SOURCES, savedEnabledLyrics)
            persistence.saveString(DesktopLyricsClient.KEY_LYRICS_SOURCES_SEEN, savedSeenLyrics)
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `apple music quality mapping prefers AAC_256 for generic tiers and verification prompt cancels cleanly`() {
        val appleMusicExt = DesktopInstalledExtension(
            id = "apple-music",
            displayName = "Apple Music",
            qualityOptions = listOf(
                DesktopExtensionQualityOption(id = "AAC_256", label = "AAC 256kbps"),
                DesktopExtensionQualityOption(id = "ALAC_LOSSLESS", label = "ALAC Lossless"),
            ),
        )
        assertEquals("AAC_256", DesktopExtensionSource.mapQuality("AUTO", appleMusicExt))
        assertEquals("AAC_256", DesktopExtensionSource.mapQuality("LOSSLESS", appleMusicExt))
        assertEquals("AAC_256", DesktopExtensionSource.mapQuality("HI_RES", appleMusicExt))
        assertEquals("AAC_256", DesktopExtensionSource.mapQuality("HI_RES_LOSSLESS", appleMusicExt))
        assertEquals("DOLBY_ATMOS", DesktopExtensionSource.mapQuality("DOLBY_ATMOS", appleMusicExt))
        assertEquals("ALAC_LOSSLESS", DesktopExtensionSource.mapQuality("ALAC_LOSSLESS", appleMusicExt))

        DesktopExtensionAuth.cancelVerification("apple-music")
        assertEquals(null, DesktopExtensionAuth.activePrompt.value)
    }

    private fun createZip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
