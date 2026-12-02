package com.music.bitchord.desktop

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

internal sealed interface DesktopAutoUpdateState {
    data object Idle : DesktopAutoUpdateState

    data class Downloading(
        val version: String,
        val assetName: String,
        val bytesDownloaded: Long,
        val totalBytes: Long?,
    ) : DesktopAutoUpdateState

    data class Verifying(
        val version: String,
        val assetName: String,
    ) : DesktopAutoUpdateState

    data class ReadyToApply(
        val version: String,
        val assetName: String,
        val stagedFile: Path,
        val sha256Hex: String,
        val notes: String?,
        val isPrerelease: Boolean = false,
    ) : DesktopAutoUpdateState

    data class Applying(
        val version: String,
    ) : DesktopAutoUpdateState

    data class Error(
        val version: String?,
        val message: String,
    ) : DesktopAutoUpdateState
}

internal sealed interface DesktopAutoUpdateTarget {
    data class LinuxAppImage(val executablePath: Path) : DesktopAutoUpdateTarget
    data class WindowsPortable(val rootDir: Path) : DesktopAutoUpdateTarget
    data class WindowsInstaller(val appExePath: Path? = null) : DesktopAutoUpdateTarget
}

/**
 * In-app auto-updater for BitChord Desktop.
 *
 * Downloads release payloads in the background, verifies SHA-256 checksums against
 * release metadata (`digest`, `.sha256`, `SHA256SUMS.txt`, or release notes),
 * stages the verified artifact, and safely replaces & relaunches supported
 * standalone distributions (Linux AppImage and Windows Portable ZIP).
 */
internal object DesktopAutoUpdater {

    private const val BUFFER_SIZE = 64 * 1024
    private const val PROGRESS_EMIT_STEP_BYTES = 128 * 1024L
    private const val USER_AGENT = "BitChord-Desktop-Updater"

    private val updaterScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJob = AtomicReference<Job?>(null)
    private val prepareRestartHook = AtomicReference<(() -> Unit)?>(null)

    private val _state = MutableStateFlow<DesktopAutoUpdateState>(DesktopAutoUpdateState.Idle)
    val state: StateFlow<DesktopAutoUpdateState> = _state.asStateFlow()

    val target: DesktopAutoUpdateTarget? by lazy {
        val codeSourcePath = runCatching {
            Path.of(DesktopAutoUpdater::class.java.protectionDomain.codeSource.location.toURI()).toString()
        }.getOrNull()
        resolveSelfUpdateTarget(
            installType = DesktopSystemInfo.installType,
            appImageEnv = System.getenv("APPIMAGE"),
            codeSourcePath = codeSourcePath,
        )
    }

    val isSelfUpdateSupported: Boolean
        get() = target != null

    fun bindPrepareRestartHook(hook: () -> Unit) {
        prepareRestartHook.set(hook)
    }

    fun stagingRoot(): Path =
        DesktopSingleInstance.defaultStateDirectory().resolve("updates")

    fun startBackgroundDownload(
        update: DesktopUpdateChecker.UpdateInfo,
        channel: DesktopUpdateChannel = DesktopUpdateSettings.channel(),
    ) {
        if (!isSelfUpdateSupported) return
        if (!DesktopUpdateChecker.matchesChannel(update, channel)) return
        val current = _state.value
        if (current is DesktopAutoUpdateState.Downloading && current.version == update.version) return
        if (current is DesktopAutoUpdateState.Verifying && current.version == update.version) return
        if (current is DesktopAutoUpdateState.ReadyToApply && current.version == update.version) return
        if (current is DesktopAutoUpdateState.Applying) return

        activeJob.getAndSet(null)?.cancel()
        val job = updaterScope.launch {
            downloadAndVerify(update, channel = channel)
        }
        activeJob.set(job)
    }

    fun cancelDownload() {
        activeJob.getAndSet(null)?.cancel()
        if (_state.value is DesktopAutoUpdateState.Downloading || _state.value is DesktopAutoUpdateState.Verifying) {
            _state.value = DesktopAutoUpdateState.Idle
        }
    }

    fun resetForChannelSwitch() {
        activeJob.getAndSet(null)?.cancel()
        if (_state.value !is DesktopAutoUpdateState.Applying) {
            _state.value = DesktopAutoUpdateState.Idle
        }
    }

    suspend fun downloadAndVerify(
        update: DesktopUpdateChecker.UpdateInfo,
        stagingBaseDir: Path = stagingRoot(),
        channel: DesktopUpdateChannel = DesktopUpdateSettings.channel(),
    ): DesktopAutoUpdateState = withContext(Dispatchers.IO) {
        if (!DesktopUpdateChecker.matchesChannel(update, channel)) {
            if (_state.value !is DesktopAutoUpdateState.Applying) {
                _state.value = DesktopAutoUpdateState.Idle
            }
            return@withContext DesktopAutoUpdateState.Idle
        }
        val asset = DesktopUpdateChecker.preferredAsset(update.assets)
        if (asset == null) {
            val err = DesktopAutoUpdateState.Error(
                version = update.version,
                message = DesktopStrings["d_update_error", "An error occurred while checking for updates."],
            )
            _state.value = err
            return@withContext err
        }

        val versionDir = stagingBaseDir.resolve(sanitizePathComponent(update.version))
        Files.createDirectories(versionDir)
        cleanupOtherVersionDirs(stagingBaseDir, keepDirName = versionDir.fileName.toString())

        val safeAssetName = sanitizePathComponent(asset.name)
        val stagedFile = versionDir.resolve(safeAssetName)
        val partFile = versionDir.resolve("$safeAssetName.part")

        try {
            val expectedSha256 = resolveExpectedSha256(update, asset) { url ->
                fetchText(url)
            }
            if (expectedSha256 == null) {
                val err = DesktopAutoUpdateState.Error(
                    version = update.version,
                    message = DesktopStrings.format(
                        "d_update_checksum_missing",
                        asset.name,
                        fallback = "Could not find a SHA-256 checksum for %s.",
                    ),
                )
                _state.value = err
                return@withContext err
            }

            // Reuse already downloaded & verified artifact if present.
            if (Files.isRegularFile(stagedFile) && verifyFileSha256(stagedFile, expectedSha256)) {
                val ready = DesktopAutoUpdateState.ReadyToApply(
                    version = update.version,
                    assetName = asset.name,
                    stagedFile = stagedFile,
                    sha256Hex = expectedSha256,
                    notes = update.notes,
                    isPrerelease = update.isPrerelease || DesktopUpdateChecker.isPrereleaseVersion(update.version),
                )
                _state.value = ready
                return@withContext ready
            }

            Files.deleteIfExists(stagedFile)
            Files.deleteIfExists(partFile)

            _state.value = DesktopAutoUpdateState.Downloading(
                version = update.version,
                assetName = asset.name,
                bytesDownloaded = 0L,
                totalBytes = asset.sizeBytes,
            )

            downloadToFile(
                url = asset.downloadUrl,
                destFile = partFile,
                expectedSize = asset.sizeBytes,
            ) { downloaded, total ->
                _state.value = DesktopAutoUpdateState.Downloading(
                    version = update.version,
                    assetName = asset.name,
                    bytesDownloaded = downloaded,
                    totalBytes = total,
                )
            }

            _state.value = DesktopAutoUpdateState.Verifying(
                version = update.version,
                assetName = asset.name,
            )

            if (!verifyFileSha256(partFile, expectedSha256)) {
                Files.deleteIfExists(partFile)
                val err = DesktopAutoUpdateState.Error(
                    version = update.version,
                    message = DesktopStrings[
                        "d_update_checksum_mismatch",
                        "SHA-256 verification failed. The downloaded file was removed.",
                    ],
                )
                _state.value = err
                return@withContext err
            }

            Files.move(
                partFile,
                stagedFile,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )

            val ready = DesktopAutoUpdateState.ReadyToApply(
                version = update.version,
                assetName = asset.name,
                stagedFile = stagedFile,
                sha256Hex = expectedSha256,
                notes = update.notes,
                isPrerelease = update.isPrerelease || DesktopUpdateChecker.isPrereleaseVersion(update.version),
            )
            _state.value = ready
            ready
        } catch (ce: CancellationException) {
            runCatching { Files.deleteIfExists(partFile) }
            if (_state.value is DesktopAutoUpdateState.Downloading || _state.value is DesktopAutoUpdateState.Verifying) {
                _state.value = DesktopAutoUpdateState.Idle
            }
            throw ce
        } catch (t: Throwable) {
            runCatching { Files.deleteIfExists(partFile) }
            val err = DesktopAutoUpdateState.Error(
                version = update.version,
                message = t.message ?: DesktopStrings["d_update_error", "An error occurred while checking for updates."],
            )
            _state.value = err
            err
        }
    }

    /**
     * Validates the staged payload, launches the detached OS updater script,
     * releases locks/audio, and exits the current process so the update applies cleanly.
     */
    suspend fun applyAndRestart(
        channel: DesktopUpdateChannel = DesktopUpdateSettings.channel(),
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val ready = _state.value as? DesktopAutoUpdateState.ReadyToApply
            ?: return@withContext Result.failure(IllegalStateException("No verified update ready to apply"))
        val expectedPrerelease = channel == DesktopUpdateChannel.PRERELEASE
        val actualPrerelease = ready.isPrerelease || DesktopUpdateChecker.isPrereleaseVersion(ready.version)
        if (actualPrerelease != expectedPrerelease) {
            _state.value = DesktopAutoUpdateState.Idle
            return@withContext Result.failure(IllegalStateException("Staged update does not match the active release channel"))
        }
        val updateTarget = target
            ?: return@withContext Result.failure(IllegalStateException("In-app self-update is not supported for this install type"))

        _state.value = DesktopAutoUpdateState.Applying(ready.version)
        runCatching {
            if (!verifyFileSha256(ready.stagedFile, ready.sha256Hex)) {
                Files.deleteIfExists(ready.stagedFile)
                error(DesktopStrings["d_update_checksum_mismatch", "SHA-256 verification failed. The downloaded file was removed."])
            }
            validateStagedPayload(updateTarget, ready.stagedFile)

            val pid = ProcessHandle.current().pid()
            val stageDir = ready.stagedFile.parent
            when (updateTarget) {
                is DesktopAutoUpdateTarget.LinuxAppImage -> {
                    val scriptFile = stageDir.resolve("apply-update.sh")
                    val script = buildLinuxAppImageApplyScript(
                        pid = pid,
                        stagedAppImage = ready.stagedFile,
                        targetAppImage = updateTarget.executablePath,
                        scriptFile = scriptFile,
                        stageDir = stageDir,
                    )
                    Files.writeString(scriptFile, script)
                    ensureExecutable(scriptFile)
                    ProcessBuilder("/bin/sh", scriptFile.toAbsolutePath().toString())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                }
                is DesktopAutoUpdateTarget.WindowsPortable -> {
                    val extractRoot = stageDir.resolve("extracted")
                    val payloadRoot = extractPortableZip(ready.stagedFile, extractRoot)
                    val scriptFile = stageDir.resolve("apply-update.cmd")
                    val script = buildWindowsPortableApplyScript(
                        pid = pid,
                        extractedDir = payloadRoot,
                        extractRoot = extractRoot,
                        stagedZip = ready.stagedFile,
                        targetDir = updateTarget.rootDir,
                    )
                    Files.writeString(scriptFile, script)
                    ProcessBuilder("cmd.exe", "/c", "start", "", "/min", scriptFile.toAbsolutePath().toString())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                }
                is DesktopAutoUpdateTarget.WindowsInstaller -> {
                    val isMsi = ready.stagedFile.fileName.toString().endsWith(".msi", ignoreCase = true)
                    val scriptFile = stageDir.parent.resolve("apply-installer.cmd")
                    val script = buildWindowsInstallerApplyScript(
                        pid = pid,
                        stagedInstaller = ready.stagedFile,
                        stageDir = stageDir,
                        appExePath = updateTarget.appExePath,
                        isMsi = isMsi,
                    )
                    Files.writeString(scriptFile, script)
                    ProcessBuilder("cmd.exe", "/c", "start", "", "/min", scriptFile.toAbsolutePath().toString())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                }
            }

            runCatching { prepareRestartHook.get()?.invoke() }
            runCatching { DesktopSingleInstance.release() }
            runCatching { DesktopWindowsMedia.stop() }
            exitProcess(0)
        }.onFailure { err ->
            _state.value = DesktopAutoUpdateState.Error(
                version = ready.version,
                message = DesktopStrings.format(
                    "d_update_apply_failed",
                    err.message ?: "unknown error",
                    fallback = "Failed to apply update: %s",
                ),
            )
        }
    }

    internal fun resolveSelfUpdateTarget(
        installType: InstallType,
        appImageEnv: String?,
        codeSourcePath: String?,
    ): DesktopAutoUpdateTarget? = when (installType) {
        InstallType.APPIMAGE -> {
            val raw = appImageEnv?.trim().orEmpty()
            if (raw.isEmpty()) {
                null
            } else {
                val path = Path.of(raw).toAbsolutePath().normalize()
                val parent = path.parent
                if (Files.isRegularFile(path) && parent != null && Files.isWritable(parent)) {
                    DesktopAutoUpdateTarget.LinuxAppImage(path)
                } else {
                    null
                }
            }
        }
        InstallType.WINDOWS_PORTABLE -> {
            val root = resolveWindowsPortableRoot(codeSourcePath)
            if (root != null && Files.isWritable(root)) {
                DesktopAutoUpdateTarget.WindowsPortable(root)
            } else {
                null
            }
        }
        InstallType.WINDOWS_INSTALLED -> {
            DesktopAutoUpdateTarget.WindowsInstaller(
                appExePath = resolveWindowsInstalledExe(codeSourcePath),
            )
        }
        else -> null
    }

    internal fun resolveWindowsInstalledExe(codeSourcePath: String?): Path? {
        if (codeSourcePath.isNullOrBlank()) return null
        var cursor: Path? = runCatching { Path.of(codeSourcePath).toAbsolutePath().normalize() }.getOrNull()
        repeat(4) {
            val dir = cursor ?: return null
            val candidate = dir.resolve("BitChord.exe")
            if (Files.isDirectory(dir) && Files.isRegularFile(candidate)) {
                return candidate
            }
            cursor = dir.parent
        }
        return null
    }

    internal fun resolveWindowsPortableRoot(codeSourcePath: String?): Path? {
        if (codeSourcePath.isNullOrBlank()) return null
        var cursor: Path? = runCatching { Path.of(codeSourcePath).toAbsolutePath().normalize() }.getOrNull()
        repeat(4) {
            val dir = cursor ?: return null
            if (Files.isDirectory(dir) &&
                (Files.isRegularFile(dir.resolve("BitChord.bat")) || Files.isRegularFile(dir.resolve("BitChord.vbs"))) &&
                Files.isDirectory(dir.resolve("lib"))
            ) {
                return dir
            }
            cursor = dir.parent
        }
        return null
    }

    internal suspend fun resolveExpectedSha256(
        update: DesktopUpdateChecker.UpdateInfo,
        asset: DesktopUpdateChecker.ReleaseAsset,
        fetchText: suspend (String) -> String?,
    ): String? {
        // 1. Direct GitHub REST API asset digest (`sha256:<hex>`).
        asset.digest?.let { rawDigest ->
            if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                val hex = rawDigest.substringAfter(':').trim().lowercase(Locale.ROOT)
                if (isValidSha256Hex(hex)) return hex
            }
        }

        // 2. Per-asset sidecar (`<asset>.sha256`).
        val sidecar = update.assets.firstOrNull {
            it.name.equals("${asset.name}.sha256", ignoreCase = true)
        }
        if (sidecar != null) {
            fetchText(sidecar.downloadUrl)?.let(::parseSidecarSha256)?.let { return it }
        }

        // 3. Aggregate release checksum manifest (`SHA256SUMS.txt`, `SHA256SUMS`, etc.).
        val manifest = update.assets.firstOrNull {
            it.name.equals("SHA256SUMS.txt", ignoreCase = true) ||
                it.name.equals("SHA256SUMS", ignoreCase = true) ||
                it.name.equals("checksums.txt", ignoreCase = true)
        }
        if (manifest != null) {
            fetchText(manifest.downloadUrl)?.let { text ->
                findChecksumForAsset(parseSha256Sums(text), asset.name)?.let { return it }
            }
        }

        // 4. Fallback: SHA256SUMS block pasted into the GitHub Release notes body.
        update.notes?.let { notes ->
            findChecksumForAsset(parseSha256Sums(notes), asset.name)?.let { return it }
        }

        return null
    }

    internal fun parseSha256Sums(content: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val lineRegex = Regex("""^\s*([0-9a-fA-F]{64})\s+\*?(.+?)\s*$""")
        for (rawLine in content.lineSequence()) {
            val match = lineRegex.matchEntire(rawLine) ?: continue
            val hex = match.groupValues[1].lowercase(Locale.ROOT)
            val rawName = match.groupValues[2].trim().removePrefix("./")
            if (rawName.isNotEmpty()) {
                result[rawName] = hex
                val baseName = rawName.substringAfterLast('/')
                if (baseName.isNotEmpty()) {
                    result.putIfAbsent(baseName, hex)
                }
            }
        }
        return result
    }

    internal fun parseSidecarSha256(content: String): String? {
        val match = Regex("""\b([0-9a-fA-F]{64})\b""").find(content) ?: return null
        return match.groupValues[1].lowercase(Locale.ROOT)
    }

    private fun findChecksumForAsset(checksums: Map<String, String>, assetName: String): String? =
        checksums[assetName]
            ?: checksums.entries.firstOrNull { it.key.equals(assetName, ignoreCase = true) }?.value

    internal fun computeSha256Hex(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        Files.newInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun verifyFileSha256(file: Path, expectedHex: String): Boolean {
        val normalizedExpected = expectedHex.trim().lowercase(Locale.ROOT)
        if (!isValidSha256Hex(normalizedExpected) || !Files.isRegularFile(file)) return false
        val actual = computeSha256Hex(file)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.US_ASCII),
            normalizedExpected.toByteArray(Charsets.US_ASCII),
        )
    }

    internal fun extractPortableZip(zipFile: Path, destinationDir: Path): Path {
        deleteRecursively(destinationDir)
        Files.createDirectories(destinationDir)
        val rootNorm = destinationDir.toAbsolutePath().normalize()

        ZipInputStream(Files.newInputStream(zipFile).buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outPath = rootNorm.resolve(entry.name).normalize()
                if (!outPath.startsWith(rootNorm)) {
                    throw SecurityException("Blocked unsafe ZIP entry path: ${entry.name}")
                }
                if (entry.isDirectory) {
                    Files.createDirectories(outPath)
                } else {
                    outPath.parent?.let { Files.createDirectories(it) }
                    Files.copy(zis, outPath, StandardCopyOption.REPLACE_EXISTING)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        // Unwrap top-level `BitChord/` folder produced by `windowsPortable` zip task.
        val children = Files.list(rootNorm).use { stream -> stream.toList() }
        if (children.size == 1 && Files.isDirectory(children[0])) {
            val inner = children[0]
            if (Files.isDirectory(inner.resolve("lib")) || Files.isRegularFile(inner.resolve("BitChord.bat"))) {
                return inner
            }
        }
        return rootNorm
    }

    internal fun validateStagedPayload(target: DesktopAutoUpdateTarget, stagedFile: Path) {
        check(Files.isRegularFile(stagedFile)) { "Staged update file does not exist: $stagedFile" }
        when (target) {
            is DesktopAutoUpdateTarget.LinuxAppImage -> {
                val magic = ByteArray(4)
                val bytesRead = Files.newInputStream(stagedFile).use { it.read(magic) }
                val isElf = bytesRead == 4 &&
                    magic[0] == 0x7f.toByte() &&
                    magic[1] == 'E'.code.toByte() &&
                    magic[2] == 'L'.code.toByte() &&
                    magic[3] == 'F'.code.toByte()
                check(isElf) { "Staged file is not a valid Linux AppImage ELF executable" }
                ensureExecutable(stagedFile)
            }
            is DesktopAutoUpdateTarget.WindowsPortable -> {
                val testDir = stagedFile.parent.resolve("verify-zip-tmp")
                try {
                    val payloadRoot = extractPortableZip(stagedFile, testDir)
                    val libDir = payloadRoot.resolve("lib")
                    check(Files.isDirectory(libDir)) { "Portable ZIP archive is missing 'lib' directory" }
                    val hasAppJar = Files.list(libDir).use { s ->
                        s.anyMatch { it.fileName.toString().endsWith(".jar", ignoreCase = true) }
                    }
                    check(hasAppJar) { "Portable ZIP archive contains no JAR artifacts" }
                } finally {
                    deleteRecursively(testDir)
                }
            }
            is DesktopAutoUpdateTarget.WindowsInstaller -> {
                val fileName = stagedFile.fileName.toString().lowercase(Locale.ROOT)
                val magic = ByteArray(4)
                val bytesRead = Files.newInputStream(stagedFile).use { it.read(magic) }
                when {
                    fileName.endsWith(".exe") -> {
                        val isPe = bytesRead >= 2 &&
                            magic[0] == 'M'.code.toByte() &&
                            magic[1] == 'Z'.code.toByte()
                        check(isPe) { "Staged file is not a valid Windows executable (.exe)" }
                    }
                    fileName.endsWith(".msi") -> {
                        val isOle = bytesRead == 4 &&
                            magic[0] == 0xD0.toByte() &&
                            magic[1] == 0xCF.toByte() &&
                            magic[2] == 0x11.toByte() &&
                            magic[3] == 0xE0.toByte()
                        check(isOle) { "Staged file is not a valid Windows Installer package (.msi)" }
                    }
                    else -> error("Unsupported Windows installer extension: $fileName")
                }
            }
        }
    }

    internal fun buildLinuxAppImageApplyScript(
        pid: Long,
        stagedAppImage: Path,
        targetAppImage: Path,
        scriptFile: Path,
        stageDir: Path,
    ): String {
        val staged = shellQuote(stagedAppImage.toAbsolutePath().toString())
        val target = shellQuote(targetAppImage.toAbsolutePath().toString())
        val targetTmp = shellQuote("${targetAppImage.toAbsolutePath()}.tmp")
        val backup = shellQuote("${targetAppImage.toAbsolutePath()}.bak")
        val self = shellQuote(scriptFile.toAbsolutePath().toString())
        val stage = shellQuote(stageDir.toAbsolutePath().toString())
        return """
            |#!/usr/bin/env sh
            |set -eu
            |TARGET_PID="$pid"
            |i=0
            |while [ "${'$'}i" -lt 60 ]; do
            |  if ! kill -0 "${'$'}TARGET_PID" 2>/dev/null; then
            |    break
            |  fi
            |  sleep 0.25 2>/dev/null || sleep 1
            |  i=${'$'}((i + 1))
            |done
            |if [ -f $target ]; then
            |  cp -f $target $backup 2>/dev/null || true
            |fi
            |if cp -f $staged $targetTmp && chmod +x $targetTmp && mv -f $targetTmp $target; then
            |  rm -f $backup $staged $self 2>/dev/null || true
            |  rm -rf $stage 2>/dev/null || true
            |  nohup $target >/dev/null 2>&1 &
            |else
            |  rm -f $targetTmp 2>/dev/null || true
            |  if [ -f $backup ] && [ ! -f $target ]; then
            |    mv -f $backup $target 2>/dev/null || true
            |  fi
            |  exit 1
            |fi
        """.trimMargin() + "\n"
    }

    internal fun buildWindowsPortableApplyScript(
        pid: Long,
        extractedDir: Path,
        extractRoot: Path,
        stagedZip: Path,
        targetDir: Path,
    ): String {
        val src = extractedDir.toAbsolutePath().toString()
        val extRoot = extractRoot.toAbsolutePath().toString()
        val zip = stagedZip.toAbsolutePath().toString()
        val dst = targetDir.toAbsolutePath().toString()
        return """
            |${buildWindowsPidWaitLoop(pid, "apply_now")}
            |:apply_now
            |if exist "$dst\lib" rmdir /s /q "$dst\lib"
            |xcopy /E /Y /I "$src\*" "$dst\" >nul
            |if exist "$extRoot" rmdir /s /q "$extRoot"
            |if exist "$zip" del /f /q "$zip"
            |if exist "$dst\BitChord.vbs" (
            |    wscript.exe "$dst\BitChord.vbs"
            |) else if exist "$dst\BitChord.bat" (
            |    start "" /D "$dst" "$dst\BitChord.bat"
            |)
            |(goto) 2>nul & del "%~f0"
        """.trimMargin().replace("\n", "\r\n")
    }

    internal fun buildWindowsInstallerApplyScript(
        pid: Long,
        stagedInstaller: Path,
        stageDir: Path,
        appExePath: Path?,
        isMsi: Boolean,
    ): String {
        val installer = stagedInstaller.toAbsolutePath().toString()
        val stage = stageDir.toAbsolutePath().toString()
        val exe = appExePath?.toAbsolutePath()?.toString()
        val runBlock = when {
            isMsi && exe != null -> """
                |msiexec.exe /i "$installer" /passive /norestart
                |if %ERRORLEVEL% EQU 0 (
                |    if exist "$exe" start "" "$exe"
                |)
            """.trimMargin()
            isMsi -> """
                |msiexec.exe /i "$installer" /passive /norestart
            """.trimMargin()
            exe != null -> """
                |"$installer" /SP- /SILENT /CLOSEAPPLICATIONS /NORESTART /FORCECLOSEAPPLICATIONS
                |if %ERRORLEVEL% EQU 0 (
                |    if exist "$exe" start "" "$exe"
                |)
            """.trimMargin()
            else -> """
                |"$installer"
            """.trimMargin()
        }
        return """
            |${buildWindowsPidWaitLoop(pid, "run_installer")}
            |:run_installer
            |taskkill /F /IM BitChord.exe /T >nul 2>&1
            |taskkill /F /IM party-server.exe /T >nul 2>&1
            |ping -n 2 127.0.0.1 >nul
            |$runBlock
            |if exist "$installer" del /f /q "$installer"
            |if exist "$stage" rmdir /s /q "$stage"
            |(goto) 2>nul & del "%~f0"
        """.trimMargin().replace("\n", "\r\n")
    }

    private fun buildWindowsPidWaitLoop(pid: Long, doneLabel: String): String = """
        |@echo off
        |setlocal EnableExtensions
        |set "TARGET_PID=$pid"
        |set /a RETRIES=0
        |:wait_loop
        |tasklist /FI "PID eq %TARGET_PID%" /FO CSV /NH 2>nul | find "\"%TARGET_PID%\"" >nul
        |if not errorlevel 1 (
        |    set /a RETRIES+=1
        |    if %RETRIES% GEQ 20 goto $doneLabel
        |    ping -n 2 127.0.0.1 >nul
        |    goto wait_loop
        |)
        |ping -n 2 127.0.0.1 >nul
    """.trimMargin()

    private fun fetchText(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        DesktopDownloadHttp.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body.string()
        }
    }.getOrNull()

    private suspend fun downloadToFile(
        url: String,
        destFile: Path,
        expectedSize: Long?,
        onProgress: (downloaded: Long, total: Long?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val request = DesktopDownloadHttp.request(
            url = url,
            userAgent = USER_AGENT,
            headers = emptyMap(),
        )
        val call = DesktopDownloadHttp.client.newCall(request)
        val job = coroutineContext[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} downloading update archive")
                }
                val body = response.body
                val contentLength = body.contentLength().takeIf { it > 0L } ?: expectedSize
                body.byteStream().use { input ->
                    copyWithProgress(
                        input = input,
                        destFile = destFile,
                        totalBytes = contentLength,
                        isCancelled = { job?.isActive == false },
                        onProgress = onProgress,
                    )
                }
            }
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        destFile: Path,
        totalBytes: Long?,
        isCancelled: () -> Boolean,
        onProgress: (downloaded: Long, total: Long?) -> Unit,
    ) {
        val buffer = ByteArray(BUFFER_SIZE)
        var downloaded = 0L
        var lastReported = 0L
        Files.newOutputStream(destFile).use { output ->
            while (true) {
                if (isCancelled()) throw CancellationException("Update download cancelled")
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                downloaded += read
                if (downloaded - lastReported >= PROGRESS_EMIT_STEP_BYTES) {
                    lastReported = downloaded
                    onProgress(downloaded, totalBytes)
                }
            }
        }
        onProgress(downloaded, totalBytes)
    }

    private fun cleanupOtherVersionDirs(root: Path, keepDirName: String) {
        if (!Files.isDirectory(root)) return
        runCatching {
            Files.list(root).use { stream ->
                stream.filter { Files.isDirectory(it) && it.fileName.toString() != keepDirName }
                    .forEach(::deleteRecursively)
            }
        }
    }

    private fun deleteRecursively(path: Path) {
        if (!Files.exists(path)) return
        runCatching {
            Files.walk(path).use { walk ->
                walk.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private fun ensureExecutable(path: Path) {
        runCatching {
            val perms = Files.getPosixFilePermissions(path).toMutableSet()
            perms.add(PosixFilePermission.OWNER_EXECUTE)
            perms.add(PosixFilePermission.GROUP_EXECUTE)
            perms.add(PosixFilePermission.OTHERS_EXECUTE)
            Files.setPosixFilePermissions(path, perms)
        }.onFailure {
            File(path.toUri()).setExecutable(true, false)
        }
    }

    private fun isValidSha256Hex(value: String): Boolean =
        value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

    private fun sanitizePathComponent(raw: String): String =
        raw.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifBlank { "update" }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"
}
