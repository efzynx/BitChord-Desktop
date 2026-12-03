package com.music.bitchord.desktop

import java.lang.management.ManagementFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Predefined JVM heap and garbage-collector profiles for BitChord Desktop.
 *
 * Launcher scripts (`AppRun`, `bitchord` wrapper, and `BitChord.bat`) read the persisted
 * `jvm-profile.flags` file on startup so changes take effect cleanly on the next launch.
 */
internal enum class DesktopJvmMemoryProfile(
    val minHeapMb: Int,
    val maxHeapMb: Int,
    val gcLabel: String,
    val jvmFlags: List<String>,
) {
    COMPACT(
        minHeapMb = 48,
        maxHeapMb = 384,
        gcLabel = "G1GC",
        jvmFlags = listOf(
            "-Xms48m",
            "-Xmx384m",
            "-XX:+UseG1GC",
            "-XX:MaxGCPauseMillis=25",
            "-Xshare:auto",
        ),
    ),
    BALANCED(
        minHeapMb = 64,
        maxHeapMb = 512,
        gcLabel = "G1GC",
        jvmFlags = listOf(
            "-Xms64m",
            "-Xmx512m",
            "-XX:+UseG1GC",
            "-XX:MaxGCPauseMillis=25",
            "-Xshare:auto",
        ),
    ),
    HIGH_CAPACITY(
        minHeapMb = 128,
        maxHeapMb = 1024,
        gcLabel = "G1GC",
        jvmFlags = listOf(
            "-Xms128m",
            "-Xmx1024m",
            "-XX:+UseG1GC",
            "-XX:MaxGCPauseMillis=25",
            "-Xshare:auto",
        ),
    ),
    LOW_LATENCY(
        minHeapMb = 128,
        maxHeapMb = 768,
        gcLabel = "ZGC",
        jvmFlags = listOf(
            "-Xms128m",
            "-Xmx768m",
            "-XX:+UseZGC",
            "-Xshare:auto",
        ),
    );

    companion object {
        fun stored(raw: String): DesktopJvmMemoryProfile =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

internal data class JvmRuntimeTelemetry(
    val usedMb: Long,
    val committedMb: Long,
    val maxMb: Long,
    val activeGc: String,
)

internal object DesktopJvmProfile {
    private const val KEY_PROFILE = "jvm_memory_profile"
    internal const val FLAGS_FILE_NAME = "jvm-profile.flags"

    private val _profile = MutableStateFlow(
        DesktopJvmMemoryProfile.stored(
            DesktopPersistence().string(KEY_PROFILE, DesktopJvmMemoryProfile.BALANCED.name),
        ),
    )
    val profile: StateFlow<DesktopJvmMemoryProfile> = _profile.asStateFlow()

    val startupProfile: DesktopJvmMemoryProfile by lazy {
        detectStartupProfile()
    }

    private val _restartRequired = MutableStateFlow(_profile.value != startupProfile)
    val restartRequired: StateFlow<Boolean> = _restartRequired.asStateFlow()

    fun setProfile(
        next: DesktopJvmMemoryProfile,
        directory: Path = DesktopLocalMetadata.defaultDataDirectory(),
    ) {
        _profile.value = next
        DesktopPersistence().saveString(KEY_PROFILE, next.name)
        writeFlagsFile(next, directory)
        syncWindowsLauncherConfigIfWritable(next)
        _restartRequired.value = next != startupProfile
    }

    internal fun reconcileWindowsLauncherConfig() {
        syncWindowsLauncherConfigIfWritable(_profile.value)
    }

    internal fun syncWindowsLauncherConfigIfWritable(
        profile: DesktopJvmMemoryProfile,
        cfgPath: Path? = if (DesktopPlatform.isWindows) resolveWindowsJpackageConfigPath() else null,
    ): Boolean {
        val target = cfgPath ?: return false
        if (!Files.isRegularFile(target) || !Files.isWritable(target)) return false
        return runCatching {
            val existing = Files.readString(target, StandardCharsets.UTF_8)
            val updated = rewriteJpackageConfig(existing, profile)
            if (updated != existing) {
                Files.writeString(target, updated, StandardCharsets.UTF_8)
            }
            true
        }.getOrDefault(false)
    }

    internal fun resolveWindowsJpackageConfigPath(
        appPathProperty: String? = System.getProperty("jpackage.app-path"),
        codeSourcePath: String? = runCatching {
            DesktopJvmProfile::class.java.protectionDomain?.codeSource?.location?.toURI()?.let(Path::of)?.toString()
        }.getOrNull(),
    ): Path? {
        appPathProperty?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val exe = runCatching { Path.of(raw).toAbsolutePath().normalize() }.getOrNull()
            val candidate = exe?.parent?.resolve("app")?.resolve("BitChord.cfg")
            if (candidate != null && Files.isRegularFile(candidate)) return candidate
        }
        codeSourcePath?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            var cursor = runCatching { Path.of(raw).toAbsolutePath().normalize() }.getOrNull()
            repeat(3) {
                val dir = cursor ?: return@let
                val direct = dir.resolve("BitChord.cfg")
                if (Files.isDirectory(dir) && Files.isRegularFile(direct)) return direct
                val nested = dir.resolve("app").resolve("BitChord.cfg")
                if (Files.isDirectory(dir) && Files.isRegularFile(nested)) return nested
                cursor = dir.parent
            }
        }
        return null
    }

    internal fun rewriteJpackageConfig(
        content: String,
        profile: DesktopJvmMemoryProfile,
    ): String {
        val newline = if ("\r\n" in content) "\r\n" else "\n"
        val hadTrailingNewline = content.endsWith("\n")
        val lines = content.split(Regex("\r?\n"))
        val out = ArrayList<String>(lines.size + profile.jvmFlags.size)
        var inserted = false
        for (index in lines.indices) {
            val line = lines[index]
            if (index == lines.lastIndex && line.isEmpty() && hadTrailingNewline) continue
            if (isManagedJvmOptionLine(line)) continue
            out += line
            if (line.trim() == "[JavaOptions]" && !inserted) {
                profile.jvmFlags.forEach { flag -> out += "java-options=$flag" }
                inserted = true
            }
        }
        if (!inserted) {
            out += "[JavaOptions]"
            profile.jvmFlags.forEach { flag -> out += "java-options=$flag" }
        }
        return out.joinToString(newline) + if (hadTrailingNewline) newline else ""
    }

    private fun isManagedJvmOptionLine(line: String): Boolean {
        val trimmed = line.trimStart()
        if (!trimmed.startsWith("java-options=")) return false
        val opt = trimmed.removePrefix("java-options=")
        return opt.startsWith("-Xms") ||
            opt.startsWith("-Xmx") ||
            opt.startsWith("-XX:+Use") ||
            opt.startsWith("-XX:MaxGCPauseMillis") ||
            opt.startsWith("-XX:G1PeriodicGC") ||
            opt.startsWith("-Xshare:")
    }

    fun flagsString(profile: DesktopJvmMemoryProfile): String =
        profile.jvmFlags.joinToString(" ")

    fun flagsFile(directory: Path = DesktopLocalMetadata.defaultDataDirectory()): Path =
        directory.resolve(FLAGS_FILE_NAME)

    fun writeFlagsFile(
        profile: DesktopJvmMemoryProfile,
        directory: Path = DesktopLocalMetadata.defaultDataDirectory(),
    ): Path {
        val target = flagsFile(directory)
        runCatching {
            Files.createDirectories(directory)
            val tmp = Files.createTempFile(directory, "jvm-profile-", ".tmp")
            Files.writeString(tmp, flagsString(profile), StandardCharsets.UTF_8)
            runCatching {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        return target
    }

    fun readFlagsFile(directory: Path = DesktopLocalMetadata.defaultDataDirectory()): String? {
        val target = flagsFile(directory)
        if (!Files.isRegularFile(target)) return null
        return runCatching { Files.readString(target, StandardCharsets.UTF_8).trim() }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
    }

    fun runtimeTelemetry(): JvmRuntimeTelemetry {
        val rt = Runtime.getRuntime()
        val total = rt.totalMemory()
        val free = rt.freeMemory()
        val max = rt.maxMemory()
        val usedMb = ((total - free).coerceAtLeast(0L)) / (1024L * 1024L)
        val committedMb = total / (1024L * 1024L)
        val maxMb = if (max == Long.MAX_VALUE) committedMb else max / (1024L * 1024L)
        val gcNames = currentGcNames()
        val activeGc = when {
            gcNames.any { it.contains("ZGC", ignoreCase = true) } -> "ZGC"
            gcNames.any { it.contains("G1", ignoreCase = true) } -> "G1GC"
            gcNames.isNotEmpty() -> gcNames.first()
            else -> "Default"
        }
        return JvmRuntimeTelemetry(
            usedMb = usedMb,
            committedMb = committedMb,
            maxMb = maxMb,
            activeGc = activeGc,
        )
    }

    fun trimMemoryNow() {
        DesktopArtworkCache.trimMemory()
        DesktopAudioSpectrumAnalyzer.trimMemory()
        System.gc()
    }

    internal fun currentGcNames(): List<String> = runCatching {
        ManagementFactory.getGarbageCollectorMXBeans().map { it.name }
    }.getOrDefault(emptyList())

    internal fun detectStartupProfile(
        maxMemoryBytes: Long = Runtime.getRuntime().maxMemory(),
        gcNames: List<String> = currentGcNames(),
    ): DesktopJvmMemoryProfile {
        val isZgc = gcNames.any { it.contains("ZGC", ignoreCase = true) }
        if (isZgc) return DesktopJvmMemoryProfile.LOW_LATENCY
        val maxMb = maxMemoryBytes / (1024L * 1024L)
        return when {
            maxMb <= 420L -> DesktopJvmMemoryProfile.COMPACT
            maxMb >= 900L -> DesktopJvmMemoryProfile.HIGH_CAPACITY
            else -> DesktopJvmMemoryProfile.BALANCED
        }
    }
}
