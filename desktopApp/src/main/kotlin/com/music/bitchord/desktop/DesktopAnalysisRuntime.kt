package com.music.bitchord.desktop

import com.music.bitchord.playback.smart.AnalysisLog
import com.music.bitchord.playback.smart.NativeAnalysisLibrary
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicBoolean

/** Unpacks what the analyser needs out of the jar, once per install. */
internal object DesktopAnalysisRuntime {

    private val started = AtomicBoolean(false)

    /** Where unpacked resources live, alongside the desktop log. */
    private val home: Path by lazy {
        if (DesktopPlatform.isWindows) {
            DesktopSingleInstance.defaultStateDirectory().resolve("analysis")
        } else {
            val base = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}/.local/share"
            Path.of(base, "bitchord", "analysis")
        }
    }

    /** Where unpacked resources and cached analyses live. */
    fun analysisHome(): java.io.File = home.toFile().also { Files.createDirectories(home) }

    /** True once the native analyser is loaded and usable. */
    val available: Boolean get() = ensureStarted().let { NativeAnalysisLibrary.available }

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        AnalysisLog.install { message, error ->
            DesktopTrackLog.log(
                when {
                    error == null -> message
                    else -> "$message: ${error.message}" + hintFor(error)
                },
            )
        }
        NativeAnalysisLibrary.install {
            // `mapLibraryName` gives `libbitchord_analysis.so` on Linux and `bitchord_analysis.dll`
            // on Windows.
            val fileName = System.mapLibraryName(NativeAnalysisLibrary.LIBRARY_NAME)
            System.load(unpack("/native/$fileName", fileName).toString())
        }
    }

    /** A sentence worth adding to a failure whose real cause is off-screen. */
    private fun hintFor(error: Throwable): String {
        if (!DesktopPlatform.isWindows) return ""
        val text = generateSequence(error, Throwable::cause).mapNotNull { it.message }.joinToString(" ")
        val missingRuntime = "dependent libraries" in text ||
            "OrtSession" in text ||
            "onnxruntime" in text && "UnsatisfiedLink" in error::class.java.simpleName
        return if (missingRuntime) {
            " — install the Microsoft Visual C++ Redistributable (x64); ONNX Runtime is built against it"
        } else {
            ""
        }
    }

    /**
     * Unpacks and loads a native library that travels in the jar.
     *
     * The analyser's own load goes through [NativeAnalysisLibrary]; this is the
     * same unpack for anything else that ships beside it, so there is one place
     * that knows where the jar keeps them.
     */
    fun loadNative(name: String) {
        val fileName = System.mapLibraryName(name)
        System.load(unpack("/native/$fileName", fileName).toString())
    }

    /** Unpacks a native shared library from jar resources and returns its filesystem path, if bundled. */
    internal fun unpackNative(name: String): Path? = runCatching {
        val fileName = System.mapLibraryName(name)
        unpack("/native/$fileName", fileName)
    }.getOrNull()

    /** The absolute path of a model, unpacked on first use. */
    fun modelPath(asset: String): String = unpack("/models/$asset", asset).toString()

    /**
     * Copies a classpath resource to [name] under [home], skipping the copy when the file already
     * matches the expected size and stamp/timestamp without re-reading the binary on every boot.
     */
    private fun unpack(resource: String, name: String): Path {
        Files.createDirectories(home)
        val target = home.resolve(name)
        val stampFile = home.resolve("$name.stamp")
        val connection = javaClass.getResource(resource)?.openConnection()
        val expected = connection?.contentLengthLong ?: -1L
        val builtAt = connection?.lastModified ?: 0L
        val appVer = System.getProperty("bitchord.version").orEmpty()
        val expectedStamp = "$expected:$builtAt:$appVer"
        val existingSize = if (Files.exists(target)) Files.size(target) else -1L
        val existingModified = if (Files.exists(target)) Files.getLastModifiedTime(target).toMillis() else 0L
        val storedStamp = runCatching {
            if (Files.isRegularFile(stampFile)) Files.readString(stampFile, StandardCharsets.UTF_8).trim() else null
        }.getOrNull()

        if (shouldReuseUnpackedFile(existingSize, expected, existingModified, builtAt, storedStamp, expectedStamp)) {
            return target
        }

        val stream = javaClass.getResourceAsStream(resource)
            ?: error("$resource is missing from this build")
        stream.use { input ->
            val partial = home.resolve("$name.partial")
            Files.copy(input, partial, StandardCopyOption.REPLACE_EXISTING)
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING)
            runCatching { Files.writeString(stampFile, expectedStamp, StandardCharsets.UTF_8) }
        }
        return target
    }

    internal fun shouldReuseUnpackedFile(
        targetSize: Long,
        expectedSize: Long,
        targetModifiedMs: Long,
        builtAtMs: Long,
        storedStamp: String?,
        expectedStamp: String,
    ): Boolean {
        if (targetSize <= 0L || expectedSize <= 0L || targetSize != expectedSize) return false
        if (storedStamp == expectedStamp && builtAtMs > 0L && targetModifiedMs >= builtAtMs) return true
        return storedStamp == expectedStamp && storedStamp.isNotBlank() && builtAtMs <= 0L
    }
}
