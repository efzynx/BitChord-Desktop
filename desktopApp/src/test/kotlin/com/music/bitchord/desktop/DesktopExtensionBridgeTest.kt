package com.music.bitchord.desktop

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

            // Downloading directly from an unverified signed-session extension is blocked.
            val blocked = runBlocking {
                DesktopExtensionSource.stream(
                    DesktopExtensionBridge.listInstalled(installRoot).getOrThrow().first { it.id == "qobuz-verify" },
                    song,
                    interactiveVerify = false,
                )
            }
            assertTrue(blocked.isFailure)
        } finally {
            DesktopExtensionBridge.installRootOverride = null
            DesktopExtensionBridge.workRootOverride = null
            tempDir.deleteRecursively()
        }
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
