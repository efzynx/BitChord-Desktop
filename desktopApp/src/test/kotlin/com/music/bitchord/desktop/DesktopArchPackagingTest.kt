package com.music.bitchord.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.io.File

class DesktopArchPackagingTest {

    @Test
    fun `version formatters preserve distro upgrade ordering for pre-release and stable tags`() {
        assertEquals("1.10.1rc1", DesktopUpdateChecker.formatArchPkgVersion("1.10.1-rc.1"))
        assertEquals("1.10.1alpha1", DesktopUpdateChecker.formatArchPkgVersion("v1.10.1-alpha.1"))
        assertEquals("1.10.1beta6", DesktopUpdateChecker.formatArchPkgVersion("1.10.1-beta.6"))
        assertEquals("1.10.1", DesktopUpdateChecker.formatArchPkgVersion("v1.10.1"))

        assertEquals("1.10.1~rc.1", DesktopUpdateChecker.formatDebRpmVersion("v1.10.1-rc.1"))
        assertEquals("1.10.1~beta.6", DesktopUpdateChecker.formatDebRpmVersion("1.10.1-beta.6"))
        assertEquals("1.10.1", DesktopUpdateChecker.formatDebRpmVersion("1.10.1"))
    }

    @Test
    fun `detectLinuxInstallType distinguishes dpkg, pacman, rpm, local user, and standalone installs`() {
        assertEquals(
            InstallType.DEB,
            DesktopSystemInfo.detectLinuxInstallType(
                appPath = "/opt/bitchord/lib/app/bitchord.jar",
                userHome = "/home/user",
                hasDpkgRecord = true,
                hasArchPacmanRecord = false,
                hasRpmRecord = false,
            ),
        )
        assertEquals(
            InstallType.ARCH,
            DesktopSystemInfo.detectLinuxInstallType(
                appPath = "/opt/bitchord/lib/app/bitchord.jar",
                userHome = "/home/user",
                hasDpkgRecord = false,
                hasArchPacmanRecord = true,
                hasRpmRecord = false,
            ),
        )
        assertEquals(
            InstallType.RPM,
            DesktopSystemInfo.detectLinuxInstallType(
                appPath = "/opt/bitchord/lib/app/bitchord.jar",
                userHome = "/home/user",
                hasDpkgRecord = false,
                hasArchPacmanRecord = false,
                hasRpmRecord = true,
            ),
        )
        assertEquals(
            InstallType.LOCAL_USER,
            DesktopSystemInfo.detectLinuxInstallType(
                appPath = "/home/user/.local/share/bitchord/app/bitchord.jar",
                userHome = "/home/user",
                hasDpkgRecord = false,
                hasArchPacmanRecord = false,
                hasRpmRecord = false,
            ),
        )
    }

    @Test
    fun `hasPacmanPackageDir detects installed bitchord pacman entries`() {
        val tempRoot = Files.createTempDirectory("bitchord-pacman-test")
        try {
            assertFalse(DesktopSystemInfo.hasPacmanPackageDir(tempRoot.toFile()))
            Files.createDirectory(tempRoot.resolve("bitchord-1.10.1rc1-1"))
            assertTrue(DesktopSystemInfo.hasPacmanPackageDir(tempRoot.toFile()))
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun `preferredInstallerUrl selects pkg tar zst for Arch and system package managers expose upgrade commands`() {
        val assets = listOf(
            DesktopUpdateChecker.ReleaseAsset("BitChord-1.10.1-x86_64.AppImage", "https://example.invalid/appimage", 10L),
            DesktopUpdateChecker.ReleaseAsset("bitchord_1.10.1_amd64.deb", "https://example.invalid/deb", 10L),
            DesktopUpdateChecker.ReleaseAsset("bitchord-1.10.1.x86_64.rpm", "https://example.invalid/rpm", 10L),
            DesktopUpdateChecker.ReleaseAsset("bitchord-1.10.1-1-x86_64.pkg.tar.zst", "https://example.invalid/arch", 10L),
        )
        assertEquals(
            "https://example.invalid/arch",
            DesktopUpdateChecker.preferredInstallerUrl(assets, InstallType.ARCH),
        )
        assertTrue(InstallType.ARCH.isSystemPackageManaged)
        assertTrue(InstallType.DEB.isSystemPackageManaged)
        assertTrue(InstallType.RPM.isSystemPackageManaged)
        assertFalse(InstallType.APPIMAGE.isSystemPackageManaged)
        assertEquals("1.10.1", DesktopSystemInfo.BASE_UPSTREAM_VERSION)
        assertEquals("sudo dnf upgrade --refresh bitchord", InstallType.RPM.upgradeCommand)

        val repoScript = File("packaging/linux-repo/update-linux-repo.sh").let {
            if (it.exists()) it else File("desktopApp/packaging/linux-repo/update-linux-repo.sh")
        }
        assertTrue(repoScript.readText().contains("metadata_expire=5m"))
    }
}
