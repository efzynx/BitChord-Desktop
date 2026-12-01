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
            "-XX:+UseStringDeduplication",
            "-XX:G1PeriodicGCInterval=5000",
            "-XX:G1PeriodicGCSystemLoadThreshold=0",
            "-XX:SoftRefLRUPolicyMSPerMB=250",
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
            "-XX:+UseStringDeduplication",
            "-XX:G1PeriodicGCInterval=10000",
            "-XX:G1PeriodicGCSystemLoadThreshold=0",
            "-XX:SoftRefLRUPolicyMSPerMB=250",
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
            "-XX:+UseStringDeduplication",
            "-XX:G1PeriodicGCInterval=15000",
            "-XX:G1PeriodicGCSystemLoadThreshold=0",
            "-XX:SoftRefLRUPolicyMSPerMB=250",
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
            "-XX:SoftRefLRUPolicyMSPerMB=250",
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
        _restartRequired.value = next != startupProfile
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
