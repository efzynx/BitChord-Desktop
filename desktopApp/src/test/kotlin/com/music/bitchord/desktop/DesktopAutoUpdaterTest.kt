package com.music.bitchord.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class DesktopAutoUpdaterTest {

    @Test
    fun `parseSha256Sums and parseSidecarSha256 handle standard and annotated formats`() {
        val sample = """
            ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789  ./BitChord-1.10.2-x86_64.AppImage
            0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef *BitChord-1.10.2-windows-portable.zip
            # comment line
            not-a-checksum  ignored.txt
        """.trimIndent()

        val parsed = DesktopAutoUpdater.parseSha256Sums(sample)
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            parsed["BitChord-1.10.2-x86_64.AppImage"],
        )
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            parsed["BitChord-1.10.2-windows-portable.zip"],
        )
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            DesktopAutoUpdater.parseSidecarSha256("SHA256 = ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789  file"),
        )
        assertNull(DesktopAutoUpdater.parseSidecarSha256("too-short-hash"))
    }

    @Test
    fun `resolveExpectedSha256 honors digest, sidecar, SHA256SUMS, and release notes fallback`() = runBlocking {
        val hexA = "a".repeat(64)
        val hexB = "b".repeat(64)
        val hexC = "c".repeat(64)
        val hexD = "d".repeat(64)

        val assetWithDigest = DesktopUpdateChecker.ReleaseAsset(
            name = "BitChord-1.10.2-x86_64.AppImage",
            downloadUrl = "https://example.invalid/appimage",
            sizeBytes = 100L,
            digest = "sha256:${hexA.uppercase()}",
        )
        val plainAsset = assetWithDigest.copy(digest = null)

        // 1. Direct digest wins.
        assertEquals(
            hexA,
            DesktopAutoUpdater.resolveExpectedSha256(
                DesktopUpdateChecker.UpdateInfo("1.10.2", "https://example.invalid", assetWithDigest.downloadUrl, null, listOf(assetWithDigest)),
                assetWithDigest,
            ) { null },
        )

        // 2. Sidecar .sha256 beats SHA256SUMS.txt.
        val sidecarAsset = DesktopUpdateChecker.ReleaseAsset("BitChord-1.10.2-x86_64.AppImage.sha256", "https://example.invalid/sidecar", 10L)
        val manifestAsset = DesktopUpdateChecker.ReleaseAsset("SHA256SUMS.txt", "https://example.invalid/sums", 10L)
        assertEquals(
            hexB,
            DesktopAutoUpdater.resolveExpectedSha256(
                DesktopUpdateChecker.UpdateInfo("1.10.2", "https://example.invalid", plainAsset.downloadUrl, null, listOf(plainAsset, sidecarAsset, manifestAsset)),
                plainAsset,
            ) { url ->
                when (url) {
                    sidecarAsset.downloadUrl -> "$hexB  ${plainAsset.name}"
                    manifestAsset.downloadUrl -> "$hexC  ${plainAsset.name}"
                    else -> null
                }
            },
        )

        // 3. SHA256SUMS.txt when no sidecar exists.
        assertEquals(
            hexC,
            DesktopAutoUpdater.resolveExpectedSha256(
                DesktopUpdateChecker.UpdateInfo("1.10.2", "https://example.invalid", plainAsset.downloadUrl, null, listOf(plainAsset, manifestAsset)),
                plainAsset,
            ) { url -> if (url == manifestAsset.downloadUrl) "$hexC  ${plainAsset.name}" else null },
        )

        // 4. Release notes fallback when manifest unavailable.
        val notes = "### Verification (SHA-256)\n```text\n$hexD  ${plainAsset.name}\n```"
        assertEquals(
            hexD,
            DesktopAutoUpdater.resolveExpectedSha256(
                DesktopUpdateChecker.UpdateInfo("1.10.2", "https://example.invalid", plainAsset.downloadUrl, notes, listOf(plainAsset)),
                plainAsset,
            ) { null },
        )
    }

    @Test
    fun `computeSha256Hex and verifyFileSha256 validate integrity strictly`() {
        val tempDir = Files.createTempDirectory("bitchord-sha-test")
        try {
            val file = tempDir.resolve("payload.bin")
            val payload = "BitChord Desktop Update Payload".encodeToByteArray()
            Files.write(file, payload)
            val expected = MessageDigest.getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

            assertEquals(expected, DesktopAutoUpdater.computeSha256Hex(file))
            assertTrue(DesktopAutoUpdater.verifyFileSha256(file, expected.uppercase()))
            assertFalse(DesktopAutoUpdater.verifyFileSha256(file, "0".repeat(64)))
            assertFalse(DesktopAutoUpdater.verifyFileSha256(file, "not-valid-hex"))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `extractPortableZip unwraps BitChord folder and blocks zip-slip paths`() {
        val tempDir = Files.createTempDirectory("bitchord-zip-test")
        try {
            val zipPath = tempDir.resolve("BitChord-1.10.2-windows-portable.zip")
            ZipOutputStream(Files.newOutputStream(zipPath)).use { zos ->
                zos.putNextEntry(ZipEntry("BitChord/BitChord.bat"))
                zos.write("@echo off\r\n".encodeToByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("BitChord/lib/bitchord-app.jar"))
                zos.write(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
                zos.closeEntry()
            }

            val extractRoot = tempDir.resolve("out")
            val payloadRoot = DesktopAutoUpdater.extractPortableZip(zipPath, extractRoot)
            assertEquals(extractRoot.resolve("BitChord").normalize(), payloadRoot.normalize())
            assertTrue(Files.isRegularFile(payloadRoot.resolve("BitChord.bat")))
            assertTrue(Files.isRegularFile(payloadRoot.resolve("lib/bitchord-app.jar")))
            DesktopAutoUpdater.validateStagedPayload(
                DesktopAutoUpdateTarget.WindowsPortable(tempDir),
                zipPath,
            )

            // Malicious entry trying to escape destination directory must throw SecurityException.
            val maliciousZip = tempDir.resolve("evil.zip")
            ZipOutputStream(Files.newOutputStream(maliciousZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../../escaped.txt"))
                zos.write("pwn".encodeToByteArray())
                zos.closeEntry()
            }
            assertFailsWith<SecurityException> {
                DesktopAutoUpdater.extractPortableZip(maliciousZip, tempDir.resolve("out-evil"))
            }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `validateStagedPayload requires ELF magic for Linux AppImage`() {
        val tempDir = Files.createTempDirectory("bitchord-elf-test")
        try {
            val validAppImage = tempDir.resolve("BitChord.AppImage")
            Files.write(validAppImage, byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1))
            DesktopAutoUpdater.validateStagedPayload(
                DesktopAutoUpdateTarget.LinuxAppImage(validAppImage),
                validAppImage,
            )

            val corruptAppImage = tempDir.resolve("bad.AppImage")
            Files.writeString(corruptAppImage, "<html>404</html>")
            assertFailsWith<IllegalStateException> {
                DesktopAutoUpdater.validateStagedPayload(
                    DesktopAutoUpdateTarget.LinuxAppImage(validAppImage),
                    corruptAppImage,
                )
            }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `resolveSelfUpdateTarget identifies AppImage and Windows Portable only`() {
        val tempDir = Files.createTempDirectory("bitchord-target-test")
        try {
            val appImageFile = tempDir.resolve("BitChord.AppImage")
            Files.write(appImageFile, byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))
            val linuxTarget = DesktopAutoUpdater.resolveSelfUpdateTarget(
                installType = InstallType.APPIMAGE,
                appImageEnv = appImageFile.toString(),
                codeSourcePath = null,
            )
            assertIs<DesktopAutoUpdateTarget.LinuxAppImage>(linuxTarget)
            assertEquals(appImageFile.toAbsolutePath().normalize(), linuxTarget.executablePath)

            val portableRoot = tempDir.resolve("BitChordPortable")
            val portableLib = portableRoot.resolve("lib")
            Files.createDirectories(portableLib)
            val portableJar = portableLib.resolve("bitchord-app.jar")
            Files.write(portableJar, byteArrayOf(1, 2))
            Files.writeString(portableRoot.resolve("BitChord.bat"), "@echo off\n")

            val winTarget = DesktopAutoUpdater.resolveSelfUpdateTarget(
                installType = InstallType.WINDOWS_PORTABLE,
                appImageEnv = null,
                codeSourcePath = portableJar.toString(),
            )
            assertIs<DesktopAutoUpdateTarget.WindowsPortable>(winTarget)
            assertEquals(portableRoot.toAbsolutePath().normalize(), winTarget.rootDir)

            val installedRoot = tempDir.resolve("BitChordInstalled")
            val installedApp = installedRoot.resolve("app")
            Files.createDirectories(installedApp)
            val installedExe = installedRoot.resolve("BitChord.exe")
            val installedJar = installedApp.resolve("bitchord-app.jar")
            Files.write(installedExe, byteArrayOf('M'.code.toByte(), 'Z'.code.toByte()))
            Files.write(installedJar, byteArrayOf(1, 2))
            val installedTarget = DesktopAutoUpdater.resolveSelfUpdateTarget(
                installType = InstallType.WINDOWS_INSTALLED,
                appImageEnv = null,
                codeSourcePath = installedJar.toString(),
            )
            assertIs<DesktopAutoUpdateTarget.WindowsInstaller>(installedTarget)
            assertEquals(installedExe.toAbsolutePath().normalize(), installedTarget.appExePath)

            assertNull(DesktopAutoUpdater.resolveSelfUpdateTarget(InstallType.DEB, null, null))
            assertNull(DesktopAutoUpdater.resolveSelfUpdateTarget(InstallType.RPM, null, null))
            assertNull(DesktopAutoUpdater.resolveSelfUpdateTarget(InstallType.ARCH, null, null))
            assertNull(DesktopAutoUpdater.resolveSelfUpdateTarget(InstallType.DEV, null, null))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `validateStagedPayload verifies Windows EXE and MSI headers and builds installer script`() {
        val tempDir = Files.createTempDirectory("bitchord-win-installer-test")
        try {
            val validExe = tempDir.resolve("BitChord-1.10.2.exe")
            Files.write(validExe, byteArrayOf('M'.code.toByte(), 'Z'.code.toByte(), 0x90.toByte(), 0x00))
            DesktopAutoUpdater.validateStagedPayload(
                DesktopAutoUpdateTarget.WindowsInstaller(),
                validExe,
            )

            val validMsi = tempDir.resolve("BitChord-1.10.2.msi")
            Files.write(validMsi, byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(), 0x00))
            DesktopAutoUpdater.validateStagedPayload(
                DesktopAutoUpdateTarget.WindowsInstaller(),
                validMsi,
            )

            val badExe = tempDir.resolve("bad-setup.exe")
            Files.writeString(badExe, "not-an-exe")
            assertFailsWith<IllegalStateException> {
                DesktopAutoUpdater.validateStagedPayload(
                    DesktopAutoUpdateTarget.WindowsInstaller(),
                    badExe,
                )
            }

            val exeScript = DesktopAutoUpdater.buildWindowsInstallerApplyScript(
                pid = 777L,
                stagedInstaller = validExe,
                stageDir = tempDir,
                appExePath = Path.of("C:/Users/Test/AppData/Local/Programs/BitChord/BitChord.exe"),
                isMsi = false,
            )
            assertTrue(exeScript.contains("TARGET_PID=777"))
            assertTrue(exeScript.contains("/SILENT /CLOSEAPPLICATIONS /NORESTART /FORCECLOSEAPPLICATIONS"))
            assertTrue(exeScript.contains("taskkill /F /IM BitChord.exe"))
            assertTrue(exeScript.contains("BitChord.exe"))

            val msiScript = DesktopAutoUpdater.buildWindowsInstallerApplyScript(
                pid = 888L,
                stagedInstaller = validMsi,
                stageDir = tempDir,
                appExePath = null,
                isMsi = true,
            )
            assertTrue(msiScript.contains("msiexec.exe /i"))
            assertTrue(msiScript.contains("/passive /norestart"))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `apply script builders safely quote paths and verify asset selection`() {
        val targetLinuxPath = Path.of("/home/user/My Apps/BitChord.AppImage")
        val linuxScript = DesktopAutoUpdater.buildLinuxAppImageApplyScript(
            pid = 4242L,
            stagedAppImage = Path.of("/tmp/stage/BitChord-1.10.2.AppImage"),
            targetAppImage = targetLinuxPath,
            scriptFile = Path.of("/tmp/stage/apply-update.sh"),
            stageDir = Path.of("/tmp/stage"),
        )
        assertTrue(linuxScript.contains("TARGET_PID=\"4242\""))
        assertTrue(linuxScript.contains("'${targetLinuxPath.toAbsolutePath()}'"))
        assertTrue(linuxScript.contains("chmod +x"))

        val winScript = DesktopAutoUpdater.buildWindowsPortableApplyScript(
            pid = 9001L,
            extractedDir = Path.of("C:/Users/Test/stage/extracted/BitChord"),
            extractRoot = Path.of("C:/Users/Test/stage/extracted"),
            stagedZip = Path.of("C:/Users/Test/stage/BitChord-windows-portable.zip"),
            targetDir = Path.of("C:/Apps/BitChord Portable"),
        )
        assertTrue(winScript.contains("TARGET_PID=9001"))
        assertTrue(winScript.contains("BitChord.vbs"))
        assertTrue(winScript.contains("xcopy /E /Y /I"))

        val assets = listOf(
            DesktopUpdateChecker.ReleaseAsset("BitChord-1.10.2-x86_64.AppImage", "https://example.invalid/appimage", 100L),
            DesktopUpdateChecker.ReleaseAsset("BitChord-1.10.2-windows-portable.zip", "https://example.invalid/portable.zip", 100L),
            DesktopUpdateChecker.ReleaseAsset("SHA256SUMS.txt", "https://example.invalid/sums", 1L),
        )
        val appImage = DesktopUpdateChecker.preferredAsset(assets, InstallType.APPIMAGE)
        val portable = DesktopUpdateChecker.preferredAsset(assets, InstallType.WINDOWS_PORTABLE)
        assertNotNull(appImage)
        assertEquals("BitChord-1.10.2-x86_64.AppImage", appImage.name)
        assertNotNull(portable)
        assertEquals("BitChord-1.10.2-windows-portable.zip", portable.name)
    }

    @Test
    fun `update checker strictly isolates stable and prerelease channels`() {
        runBlocking {
        fun releaseJson(tag: String, prerelease: Boolean, draft: Boolean = false) = JsonObject(
            mapOf(
                "tag_name" to JsonPrimitive(tag),
                "prerelease" to JsonPrimitive(prerelease),
                "draft" to JsonPrimitive(draft),
            ),
        )

        val releases = listOf(
            releaseJson("v1.10.3-alpha.1", prerelease = true, draft = true),
            releaseJson("v1.10.2-beta.2", prerelease = true),
            releaseJson("v1.10.2-beta.1", prerelease = false), // tagged prerelease without GitHub flag
            releaseJson("v1.10.2", prerelease = false),
            releaseJson("v1.10.1", prerelease = false),
        )

        val pickedStable = DesktopUpdateChecker.selectTargetRelease(releases, DesktopUpdateChannel.STABLE)
        assertEquals("v1.10.2", pickedStable?.get("tag_name")?.toString()?.trim('"'))

        val pickedPre = DesktopUpdateChecker.selectTargetRelease(releases, DesktopUpdateChannel.PRERELEASE)
        assertEquals("v1.10.2-beta.2", pickedPre?.get("tag_name")?.toString()?.trim('"'))

        // When only prereleases exist, STABLE must return null.
        val preOnly = listOf(releaseJson("v1.10.2-rc.1", prerelease = true))
        assertNull(DesktopUpdateChecker.selectTargetRelease(preOnly, DesktopUpdateChannel.STABLE))

        // When only stable releases exist, PRERELEASE must return null so it doesn't cross-notify.
        val stableOnly = listOf(releaseJson("v1.10.2", prerelease = false))
        assertNull(DesktopUpdateChecker.selectTargetRelease(stableOnly, DesktopUpdateChannel.PRERELEASE))

        // SemVer prerelease precedence checks.
        assertTrue(DesktopUpdateChecker.isNewer("1.10.2-rc.1", "1.10.2-beta.2"))
        assertTrue(DesktopUpdateChecker.isNewer("1.10.2-beta.10", "1.10.2-beta.2"))
        assertTrue(DesktopUpdateChecker.isNewer("1.10.2", "1.10.2-rc.1"))
        assertFalse(DesktopUpdateChecker.isNewer("1.10.2-beta.1", "1.10.2"))

        // Auto-updater must refuse downloading an update that does not match the active channel.
        val preUpdate = DesktopUpdateChecker.UpdateInfo(
            version = "1.10.2-beta.2",
            releaseUrl = "https://example.invalid/pre",
            downloadUrl = "https://example.invalid/pre.AppImage",
            notes = null,
            assets = listOf(
                DesktopUpdateChecker.ReleaseAsset("BitChord-1.10.2-beta.2-x86_64.AppImage", "https://example.invalid/pre.AppImage", 10L),
            ),
            isPrerelease = true,
        )
        assertFalse(DesktopUpdateChecker.matchesChannel(preUpdate, DesktopUpdateChannel.STABLE))
        assertTrue(DesktopUpdateChecker.matchesChannel(preUpdate, DesktopUpdateChannel.PRERELEASE))
        val rejected = DesktopAutoUpdater.downloadAndVerify(
            update = preUpdate,
            channel = DesktopUpdateChannel.STABLE,
        )
        assertIs<DesktopAutoUpdateState.Idle>(rejected)
        }
    }
}
