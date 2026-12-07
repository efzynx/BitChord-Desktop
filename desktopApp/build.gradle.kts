import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** What the packages, the launcher and the settings footer all say. */
val appVersion: String = providers.gradleProperty("bitchord.version").orNull
    ?.removePrefix("v")
    ?.takeIf { it.isNotBlank() }
    ?: (rootProject.extra["bitchordVersionName"] as? String ?: "1.10.0")

/** Which platform this build is *for*, which is the host unless told otherwise. */
val hostIsWindows = System.getProperty("os.name").contains("Windows", ignoreCase = true)
val hostIsLinux = System.getProperty("os.name").contains("Linux", ignoreCase = true)
val hostIsMac = System.getProperty("os.name").contains("Mac", ignoreCase = true)
val targetOs: String = (providers.gradleProperty("bitchord.target").orNull ?: when {
    hostIsWindows -> "windows"
    hostIsLinux -> "linux"
    hostIsMac -> "macos"
    else -> error("BitChord desktop supports Linux, Windows, and macOS only")
}).lowercase()

val hostArch = System.getProperty("os.arch").lowercase()
val isArm64 = hostArch == "aarch64" || hostArch == "arm64"

// Windows installer metadata requires MAJOR.MINOR.BUILD even though the app's public version is
// intentionally displayed without a patch number (1.7 rather than 1.7.0).
// The build number is the desktop version code; it also keeps "-beta1" out of the numeric installer version.
val desktopVersionCode = 42
val versionParts = appVersion.substringBefore('-').split('.').filter { it.all(Char::isDigit) }
val nativePackageVersion = when {
    versionParts.size >= 3 -> versionParts.take(3).joinToString(".")
    versionParts.size == 2 -> "${versionParts[0]}.${versionParts[1]}.$desktopVersionCode"
    versionParts.size == 1 -> "${versionParts[0]}.0.$desktopVersionCode"
    else -> "1.0.0"
}

// FFmpeg decodes audio; see DesktopAudioDecoder.
val javacppVersion = "1.5.12"
val ffmpegVersion = "7.1.1-$javacppVersion"
val nativeClassifier = when (targetOs) {
    "windows" -> "windows-x86_64"
    "linux" -> "linux-x86_64"
    "macos" -> if (isArm64) "macosx-arm64" else "macosx-x86_64"
    else -> error("BitChord desktop supports Linux, Windows, and macOS only")
}
private fun readKeyValueFile(file: File, name: String): String = file
    .takeIf { it.isFile }
    ?.readLines()
    ?.asSequence()
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() && !it.startsWith("#") }
    ?.firstOrNull { line ->
        val normalized = line.removePrefix("export ").trim()
        normalized.startsWith("$name=")
    }
    ?.substringAfter('=')
    ?.trim()
    ?.removeSurrounding("\"")
    ?.removeSurrounding("'")
    ?.takeIf { it.isNotBlank() }
    .orEmpty()

private fun localProperty(name: String): String =
    readKeyValueFile(rootProject.file("local.properties"), name)
        .ifBlank { readKeyValueFile(rootProject.file(".env"), name) }
        .ifBlank { System.getenv(name).orEmpty().trim() }

val desktopModuleIndexUrl = localProperty("MODULE_INDEX_URL")
val defaultAddonBaseUrl = (
    providers.gradleProperty("defaultAddonUrl").orNull
        ?: localProperty("DEFAULT_ADDON_URL").takeIf { it.isNotBlank() }
        ?: "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id"
).trim().trimEnd('/').removeSuffix("/manifest.json").trimEnd('/')
val defaultAddonKeysRaw = (
    providers.gradleProperty("defaultAddonKey").orNull
        ?: localProperty("DEFAULT_ADDON_KEY").takeIf { it.isNotBlank() }
        ?: localProperty("ADDON_KEYS").takeIf { it.isNotBlank() }
        ?: localProperty("ADDON_PATH")
)
    .split(',')
    .map { it.trim().trim('/') }
    .filter { it.isNotBlank() }
    .joinToString(",")
val defaultAddonUrl = defaultAddonBaseUrl

// Last.fm signs every request with these, so signing in from inside the app
// needs them at hand. Supplied locally and never committed, as on Android.
val listenTogetherServer = (
    providers.gradleProperty("listenTogetherServer").orNull
        ?: localProperty("LISTEN_TOGETHER_SERVER").takeIf { it.isNotBlank() }
        ?: "https://bitchord-desktop-party.efzyn.my.id"
).trim().trimEnd('/')
val lastfmApiKey = localProperty("LASTFM_API_KEY")
val lastfmSecret = localProperty("LASTFM_SECRET")
val gdriveClientId = (
    providers.gradleProperty("gdriveClientId").orNull
        ?: localProperty("GDRIVE_CLIENT_ID")
).trim()
val gdriveClientSecret = (
    providers.gradleProperty("gdriveClientSecret").orNull
        ?: localProperty("GDRIVE_CLIENT_SECRET")
).trim()

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

dependencies {
    // Already on the classpath through the NewPipe extractor.
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.google.zxing:core:3.5.3")

    implementation(project(":shared"))
    // Its own copy of the player and pages; the phone and TV keep :sharedUi.
    implementation(project(":sharedUi"))
    // BotGuard, for the PoTokens YouTube's web clients need: the phone runs it in an Android
    // WebView, the desktop in JavaFX's (WebKit). Per-platform jars carry the natives.
    val javafxClassifier = when (targetOs) {
        "windows" -> "win"
        "macos" -> if (isArm64) "mac-aarch64" else "mac"
        else -> "linux"
    }
    listOf("base", "graphics", "controls", "media", "web").forEach { module ->
        implementation("org.openjfx:javafx-$module:21.0.10:$javafxClassifier")
    }

    // The shared player loads artwork through Coil, as the phone does.
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

    // Automix runs the same two models the Android build does.
    // ONNX Runtime dropped prebuilt macOS Intel (osx-x64) natives after 1.20.x; keep 1.29.0 on all
    // other platforms and pin macOS x86_64 to 1.20.0 (matching :shared's compileOnly API).
    val onnxruntimeVersion = if (targetOs == "macos" && !isArm64) "1.20.0" else "1.29.0"
    implementation("com.microsoft.onnxruntime:onnxruntime:$onnxruntimeVersion")

    // Decoding, resampling and demuxing for the audio engine.
    implementation("org.bytedeco:javacpp:$javacppVersion")
    implementation("org.bytedeco:javacpp:$javacppVersion:$nativeClassifier")
    implementation("org.bytedeco:ffmpeg:$ffmpegVersion")
    implementation("org.bytedeco:ffmpeg:$ffmpegVersion:$nativeClassifier")

    // The same backdrop blur the Android build uses for its floating bars.
    // Use Haze 1.7.3 across all desktop platforms to match Compose Multiplatform's ShaderBrush API.
    val desktopHazeVersion = "1.7.3"
    implementation("dev.chrisbanes.haze:haze:$desktopHazeVersion")
    implementation("dev.chrisbanes.haze:haze-materials:$desktopHazeVersion")

    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.components.resources)
    implementation(compose.materialIconsExtended)
    // The Skiko runtime rides in on this, and Skiko is per-platform.
    implementation(
        when (targetOs) {
            "windows" -> compose.desktop.windows_x64
            "macos" -> if (isArm64) compose.desktop.macos_arm64 else compose.desktop.macos_x64
            else -> compose.desktop.linux_x64
        }
    )

    implementation("io.ktor:ktor-client-core:3.0.3")
    implementation("io.ktor:ktor-client-cio:3.0.3")
    implementation("io.ktor:ktor-client-content-negotiation:3.0.3")
    // Listen Together speaks over a WebSocket; the Discord gateway already uses the same engine.
    implementation("io.ktor:ktor-client-websockets:3.0.3")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.slf4j:slf4j-nop:2.0.16")

    // Browsers keep their cookies in SQLite, and importing a session from one is how this app signs
    // in — see DesktopBrowserCookies.
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
    // Chromium protects its Windows master key with DPAPI. JNA's platform helpers let the app
    // unwrap that key in the same Windows user session without invoking a shell or exposing it.
    implementation("net.java.dev.jna:jna-platform:5.19.1")

    // Linux desktop media controls use the standard session-bus MPRIS interfaces.
    implementation("com.github.hypfvieh:dbus-java-core:5.2.0")
    implementation("com.github.hypfvieh:dbus-java-transport-junixsocket:5.2.0")

    // Same URL deobfuscation helper used by Android's StreamResolver.
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")

    // JVM equivalent of Android's QuickJS module host.
    implementation("org.graalvm.polyglot:polyglot:24.1.2")
    implementation("org.graalvm.polyglot:js:24.1.2")
    implementation("org.graalvm.js:js-language:24.1.2")

    testImplementation(kotlin("test"))
}

tasks.withType<Test> {
    systemProperty("java.awt.headless", "true")
    systemProperty("java.util.prefs.userRoot", layout.buildDirectory.dir("test-user-prefs").get().asFile.absolutePath)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

/** Builds the Automix analyser from the same C++ the Android app compiles. */
// Per target, because both write the library under the same name and a Windows cross-build
// otherwise left a `.dll` where the next Linux run looked for its `.so`.
val analysisNativeDir = layout.buildDirectory.dir("native/$targetOs")

/** The tiny Windows frame bridge is independent of the optional analyser and SMTC libraries. */
val windowNativeDir = layout.buildDirectory.dir("native-window/$targetOs")

/** Native ALSA direct audio bridge for Linux bit-perfect playback. */
val linuxAudioNativeDir = layout.buildDirectory.dir("native-linux-audio/$targetOs")

/** Native Rust BYO extension core (`bitchord_extensions`). */
val extensionsNativeDir = layout.buildDirectory.dir("native-extensions/$targetOs")

/**
 * Whether this build is producing the analyser for a platform that is not the one running the
 * build.
 */
val crossBuildingForWindows = targetOs == "windows" && !hostIsWindows

/**
 * An executable's absolute path, from the PATH this build was invoked with.
 *
 * Resolved here rather than left to the child process. Gradle runs external
 * commands from the daemon, whose own PATH is whatever it was started with, so
 * a daemon reused from a shell that had no cmake cannot find the one the
 * current shell does — it fails with a bare "No such file or directory" while
 * `cmake --version` works fine in the terminal beside it.
 */
/**
 * Whether a tool on the PATH can actually be started.
 *
 * A PATH entry can be a wrapper script whose own interpreter is gone; it is a file, it is
 * executable, and it fails only at exec time — which surfaces as a build failure rather than as the
 * missing-tool path this build already handles.
 */
fun runs(tool: File): Boolean = runCatching {
    val process = ProcessBuilder(tool.absolutePath, "--version")
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    if (!process.waitFor(10, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        false
    } else {
        process.exitValue() == 0
    }
}.getOrDefault(false)

fun findOnPath(tool: String): File? {
    // Windows keeps the extension on the file and off the command line, so a bare name matches
    // nothing on disk: PATHEXT is the list a shell would have tried.
    val names = if (!hostIsWindows) {
        listOf(tool)
    } else {
        val extensions = System.getenv("PATHEXT").orEmpty()
            .ifBlank { ".COM;.EXE;.BAT;.CMD" }
            .split(';')
            .filter(String::isNotBlank)
        listOf(tool) + extensions.map { tool + it.lowercase() }
    }
    return System.getenv("PATH").orEmpty()
        .split(File.pathSeparator)
        .filter(String::isNotBlank)
        .flatMap { directory -> names.map { File(directory, it) } }
        // A PATHEXT match is executable by definition, and Windows' own canExecute is unreliable.
        .firstOrNull { it.isFile && (hostIsWindows || it.canExecute()) && runs(it) }
}

fun cmakeBinary(): String = findOnPath("cmake")?.absolutePath ?: "cmake"

val buildAnalysisNative by tasks.registering {
    val cmakeSource = project.file("native")
    val outputDir = analysisNativeDir.get().asFile
    val crossing = crossBuildingForWindows
    val toolchain = project.file("native/mingw-w64.cmake")
    inputs.dir(rootProject.file("native/analyzer"))
    inputs.dir(rootProject.file("app/src/main/cpp/jni"))
    inputs.dir(project.file("native"))
    inputs.property("target", targetOs)
    outputs.dir(outputDir)
    onlyIf {
        val cmake = findOnPath("cmake")
        if (cmake == null) {
            logger.lifecycle(
                "no usable cmake — building without the Automix analyser. If cmake is installed, " +
                    "a Gradle daemon started before it was on PATH may be in use: ./gradlew --stop",
            )
        }
        val compilerName = if (crossing) "x86_64-w64-mingw32-g++" else "g++"
        val compiler = targetOs != "windows" || findOnPath(compilerName) != null
        val ninja = targetOs != "windows" || findOnPath("ninja") != null
        if (cmake != null && (!compiler || !ninja)) {
            logger.lifecycle(
                "$compilerName or Ninja not found — the Windows build will have no Automix analyser. " +
                    "Install a MinGW C++ compiler and Ninja, then rebuild.",
            )
        }
        cmake != null && compiler && ninja
    }
    doLast {
        val javaHome = System.getProperty("java.home")
        val compiler = if (targetOs == "windows") {
            findOnPath(if (crossing) "x86_64-w64-mingw32-g++" else "g++")
                ?: error("the Windows C++ compiler disappeared while building the analyser")
        } else {
            null
        }
        val ninja = if (targetOs == "windows") {
            findOnPath("ninja") ?: error("Ninja disappeared while building the analyser")
        } else {
            null
        }
        providers.exec {
            commandLine(
                buildList {
                    addAll(listOf(cmakeBinary(), "-S", cmakeSource.absolutePath, "-B", outputDir.absolutePath))
                    if (targetOs == "windows") {
                        // The host may not have Visual Studio/nmake. Select the MinGW toolchain we
                        // checked above and discard any generator cached by an earlier configure.
                        addAll(
                            listOf(
                                "--fresh",
                                "-G", "Ninja",
                                "-DCMAKE_MAKE_PROGRAM=${ninja!!.absolutePath}",
                                "-DCMAKE_CXX_COMPILER=${compiler!!.absolutePath}",
                            ),
                        )
                    }
                    add("-DCMAKE_BUILD_TYPE=Release")
                    if (crossing) add("-DCMAKE_TOOLCHAIN_FILE=${toolchain.absolutePath}")
                },
            )
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
        providers.exec {
            commandLine(cmakeBinary(), "--build", outputDir.absolutePath, "--config", "Release", "-j", "4")
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
    }
}

/**
 * Builds the Win32/DWM frame bridge even when the much larger analyser build is skipped during a
 * desktop UI run. It is intentionally absent from Linux builds, whose window manager remains the
 * sole owner of decoration and behaviour.
 */
val buildWindowNative by tasks.registering {
    val cmakeSource = project.file("native/window")
    val outputDir = windowNativeDir.get().asFile
    val crossing = crossBuildingForWindows
    val toolchain = project.file("native/mingw-w64.cmake")
    inputs.dir(cmakeSource)
    inputs.property("target", targetOs)
    outputs.dir(outputDir)
    onlyIf {
        if (targetOs != "windows") return@onlyIf false
        val cmake = findOnPath("cmake")
        val compiler = findOnPath(if (crossing) "x86_64-w64-mingw32-g++" else "g++")
        val ninja = findOnPath("ninja")
        if (cmake == null || compiler == null || ninja == null) {
            logger.lifecycle(
                "cmake, Ninja, or a MinGW C++ compiler is unavailable — the Windows build will " +
                    "fall back to Compose's frameless window behaviour.",
            )
        }
        cmake != null && compiler != null && ninja != null
    }
    doLast {
        val javaHome = System.getProperty("java.home")
        val compiler = findOnPath(if (crossing) "x86_64-w64-mingw32-g++" else "g++")
            ?: error("MinGW C++ compiler disappeared while building the Windows frame")
        val ninja = findOnPath("ninja")
            ?: error("Ninja disappeared while building the Windows frame")
        providers.exec {
            commandLine(
                buildList {
                    addAll(
                        listOf(
                            cmakeBinary(),
                            "-S", cmakeSource.absolutePath,
                            "-B", outputDir.absolutePath,
                            "-G", "Ninja",
                            "-DCMAKE_MAKE_PROGRAM=${ninja.absolutePath}",
                            "-DCMAKE_CXX_COMPILER=${compiler.absolutePath}",
                            "-DCMAKE_BUILD_TYPE=Release",
                        ),
                    )
                    if (crossing) add("-DCMAKE_TOOLCHAIN_FILE=${toolchain.absolutePath}")
                },
            )
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
        providers.exec {
            commandLine(cmakeBinary(), "--build", outputDir.absolutePath, "-j", "4")
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
    }
}

/**
 * Builds the ALSA direct-output JNI bridge on Linux by dynamically resolving `libasound.so.2`
 * at runtime so builds have no compile-time dependency on ALSA development headers.
 */
val buildLinuxAudioNative by tasks.registering {
    val cmakeSource = project.file("native/linux_audio")
    val outputDir = linuxAudioNativeDir.get().asFile
    inputs.dir(cmakeSource)
    inputs.property("target", targetOs)
    outputs.dir(outputDir)
    onlyIf {
        if (targetOs != "linux") return@onlyIf false
        val cmake = findOnPath("cmake")
        val compiler = findOnPath("g++") ?: findOnPath("clang++")
        if (cmake == null || compiler == null) {
            logger.lifecycle(
                "cmake or C++ compiler unavailable — the Linux build will skip ALSA direct Bit-Perfect output.",
            )
        }
        cmake != null && compiler != null
    }
    doLast {
        val javaHome = System.getProperty("java.home")
        providers.exec {
            commandLine(
                cmakeBinary(),
                "-S", cmakeSource.absolutePath,
                "-B", outputDir.absolutePath,
                "-DCMAKE_BUILD_TYPE=Release",
            )
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
        providers.exec {
            commandLine(cmakeBinary(), "--build", outputDir.absolutePath, "--config", "Release", "-j", "4")
            environment("JAVA_HOME", javaHome)
        }.result.get().assertNormalExitValue()
    }
}

/**
 * Builds the Rust BYO extension core (`bitchord_extensions`) when Cargo and a matching toolchain
 * are available, keeping non-Rust build environments working gracefully.
 */
val buildExtensionNative by tasks.registering {
    val crateDir = project.file("native/extensions")
    val outputDir = extensionsNativeDir.get().asFile
    val crossing = crossBuildingForWindows
    val winCrossTarget = "x86_64-pc-windows-gnu"
    inputs.file(File(crateDir, "Cargo.toml"))
    inputs.dir(File(crateDir, "src"))
    inputs.property("target", targetOs)
    inputs.property("arch", hostArch)
    outputs.dir(outputDir)
    onlyIf {
        val cargo = findOnPath("cargo")
        if (cargo == null) {
            logger.lifecycle(
                "cargo unavailable — building without the native Rust extension core.",
            )
            return@onlyIf false
        }
        if (crossing) {
            val mingw = findOnPath("x86_64-w64-mingw32-gcc")
            val hasWinTarget = runCatching {
                val proc = ProcessBuilder("rustc", "--print", "target-libdir", "--target", winCrossTarget)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                proc.waitFor(10, TimeUnit.SECONDS) && proc.exitValue() == 0
            }.getOrDefault(false)
            if (mingw == null || !hasWinTarget) {
                logger.lifecycle(
                    "Windows Rust cross target ($winCrossTarget) or mingw unavailable — skipping extension native library for Windows.",
                )
                return@onlyIf false
            }
        }
        true
    }
    doLast {
        val cargo = findOnPath("cargo")?.absolutePath ?: "cargo"
        val args = buildList {
            addAll(listOf(cargo, "build", "--release", "--manifest-path", File(crateDir, "Cargo.toml").absolutePath))
            if (crossing) {
                addAll(listOf("--target", winCrossTarget))
            }
        }
        providers.exec {
            commandLine(args)
            workingDir(crateDir)
        }.result.get().assertNormalExitValue()

        val libFileName = when (targetOs) {
            "windows" -> "bitchord_extensions.dll"
            "macos" -> "libbitchord_extensions.dylib"
            else -> "libbitchord_extensions.so"
        }
        val releaseDir = if (crossing) {
            File(crateDir, "target/$winCrossTarget/release")
        } else {
            File(crateDir, "target/release")
        }
        val builtLib = File(releaseDir, libFileName)
        check(builtLib.isFile) { "Expected built Rust extension library at ${builtLib.absolutePath}" }
        outputDir.mkdirs()
        builtLib.copyTo(File(outputDir, libFileName), overwrite = true)
    }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(buildAnalysisNative, buildWindowNative, buildLinuxAudioNative, buildExtensionNative)
    from(analysisNativeDir) {
        include("*.so", "*.dll", "*.dylib")
        into("native")
    }
    from(windowNativeDir) {
        include("*.dll")
        into("native")
    }
    from(linuxAudioNativeDir) {
        include("*.so")
        into("native")
    }
    from(extensionsNativeDir) {
        include("*.so", "*.dll", "*.dylib")
        into("native")
    }
    // The Automix models, taken from the Android module rather than copied into this one.
    from(rootProject.file("app/src/main/assets")) {
        include("*.onnx")
        into("models")
    }
}

// Kotlin 2.4 no longer contributes this JVM target's compiler output to Gradle's plain `jar`
// task in this project. Compose's dev runner and the portable launcher both use that jar, so add
// the output explicitly instead of producing a resources-only application archive.
tasks.named<Jar>("jar") {
    val kotlinClasses = tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin")
    dependsOn(kotlinClasses)
    from(kotlinClasses.flatMap { it.destinationDirectory })
}

/** A Windows build that can be assembled here, since an installer cannot be. */
val windowsPortableDir = layout.buildDirectory.dir("windows-portable")

private fun shouldKeepRuntimeJarEntry(
    jarName: String,
    entryName: String,
    os: String,
    arm64: Boolean,
): Boolean = when {
    jarName.startsWith("onnxruntime-") && entryName.startsWith("ai/onnxruntime/native/") -> {
        val keepPrefix = when (os) {
            "windows" -> "ai/onnxruntime/native/win-x64/"
            "macos" -> if (arm64) "ai/onnxruntime/native/osx-aarch64/" else "ai/onnxruntime/native/osx-x64/"
            else -> if (arm64) "ai/onnxruntime/native/linux-aarch64/" else "ai/onnxruntime/native/linux-x64/"
        }
        entryName.startsWith(keepPrefix) && !entryName.contains(".dSYM/")
    }
    jarName.startsWith("sqlite-jdbc-") && entryName.startsWith("org/sqlite/native/") -> {
        val arch = if (arm64) "aarch64" else "x86_64"
        when (os) {
            "windows" -> entryName.startsWith("org/sqlite/native/Windows/$arch/")
            "macos" -> entryName.startsWith("org/sqlite/native/Mac/$arch/")
            else -> entryName.startsWith("org/sqlite/native/Linux/$arch/") ||
                entryName.startsWith("org/sqlite/native/Linux-Musl/$arch/")
        }
    }
    jarName.startsWith("jna-") && !jarName.startsWith("jna-platform-") && entryName.startsWith("com/sun/jna/") -> {
        val top = entryName.removePrefix("com/sun/jna/").substringBefore('/', "")
        val isNativeDir = top.startsWith("darwin-") ||
            top.startsWith("dragonflybsd-") ||
            top.startsWith("freebsd-") ||
            top.startsWith("linux-") ||
            top.startsWith("openbsd-") ||
            top.startsWith("sunos-") ||
            top.startsWith("win32-")
        if (!isNativeDir) {
            true
        } else {
            val keepDir = when (os) {
                "windows" -> "win32-x86-64"
                "macos" -> if (arm64) "darwin-aarch64" else "darwin-x86-64"
                else -> if (arm64) "linux-aarch64" else "linux-x86-64"
            }
            top == keepDir
        }
    }
    jarName.startsWith("junixsocket-native-common-") && entryName.startsWith("lib/") -> {
        if (os != "linux") {
            false
        } else {
            val keepPrefix = if (arm64) "lib/aarch64-Linux-clang/" else "lib/amd64-Linux-clang/"
            entryName.startsWith(keepPrefix)
        }
    }
    jarName.startsWith("quickjs-jvm") && entryName.startsWith("jni/") -> {
        val keepPrefix = when (os) {
            "windows" -> "jni/windows_x64/"
            "macos" -> if (arm64) "jni/macos_aarch64/" else "jni/macos_x64/"
            else -> if (arm64) "jni/linux_aarch64/" else "jni/linux_x64/"
        }
        entryName.startsWith(keepPrefix)
    }
    jarName.startsWith("truffle-runtime-") && entryName.startsWith("META-INF/resources/engine/libtruffleattach/") -> {
        val keepPrefix = when (os) {
            "windows" -> "META-INF/resources/engine/libtruffleattach/windows/amd64/"
            "macos" -> if (arm64) {
                "META-INF/resources/engine/libtruffleattach/darwin/aarch64/"
            } else {
                "META-INF/resources/engine/libtruffleattach/darwin/amd64/"
            }
            else -> if (arm64) {
                "META-INF/resources/engine/libtruffleattach/linux/aarch64/"
            } else {
                "META-INF/resources/engine/libtruffleattach/linux/amd64/"
            }
        }
        entryName.startsWith(keepPrefix)
    }
    else -> true
}

private fun isSlimmedMultiPlatformJar(jarName: String): Boolean =
    jarName.startsWith("onnxruntime-") ||
        jarName.startsWith("sqlite-jdbc-") ||
        (jarName.startsWith("jna-") && !jarName.startsWith("jna-platform-")) ||
        jarName.startsWith("junixsocket-native-common-") ||
        jarName.startsWith("quickjs-jvm") ||
        jarName.startsWith("truffle-runtime-")

private fun copyRuntimeJarSlimmed(source: File, target: File, os: String, arm64: Boolean) {
    if (!isSlimmedMultiPlatformJar(source.name)) {
        source.copyTo(target, overwrite = true)
        return
    }
    ZipFile(source).use { zip ->
        ZipOutputStream(target.outputStream().buffered()).use { out ->
            out.setLevel(Deflater.BEST_COMPRESSION)
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!shouldKeepRuntimeJarEntry(source.name, entry.name, os, arm64)) continue
                val copy = ZipEntry(entry.name).apply {
                    time = entry.time
                }
                out.putNextEntry(copy)
                if (!entry.isDirectory) {
                    zip.getInputStream(entry).use { it.copyTo(out) }
                }
                out.closeEntry()
            }
        }
    }
}

val slimRuntimeOutDir = layout.buildDirectory.dir("compose/slim-runtime/$targetOs-${if (isArm64) "arm64" else "x64"}")

val prepareSlimRuntimeJars by tasks.registering {
    group = "distribution"
    description = "Strips foreign-OS and foreign-arch native libraries from multi-platform runtime JARs."
    val runtime = configurations.named("runtimeClasspath")
    val outDir = slimRuntimeOutDir
    val os = targetOs
    val arm64 = isArm64

    inputs.files(runtime)
    inputs.property("targetOs", os)
    inputs.property("isArm64", arm64)
    outputs.dir(outDir)

    doLast {
        val dir = outDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()

        val seen = HashSet<String>()
        var rawBytes = 0L
        var slimBytes = 0L
        runtime.get().files
            .filter { it.isFile && it.extension.equals("jar", ignoreCase = true) }
            .forEachIndexed { index, src ->
                val outName = if (seen.add(src.name)) src.name else "${index}_${src.name}"
                val dst = File(dir, outName)
                copyRuntimeJarSlimmed(src, dst, os, arm64)
                rawBytes += src.length()
                slimBytes += dst.length()
            }
        val savedMb = (rawBytes - slimBytes) / (1024.0 * 1024.0)
        logger.lifecycle(
            String.format(
                Locale.ROOT,
                "prepareSlimRuntimeJars (%s): %.1f MB -> %.1f MB (saved %.1f MB)",
                os,
                rawBytes / (1024.0 * 1024.0),
                slimBytes / (1024.0 * 1024.0),
                savedMb,
            ),
        )
    }
}

val windowsPortableAssemble by tasks.registering {
    group = "distribution"
    description = "Lays out a Windows-runnable folder: application jars, Windows natives, launcher."
    dependsOn(tasks.named("jar"))
    val stage = windowsPortableDir.map { it.dir("BitChord") }
    val appJar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val runtime = configurations.named("runtimeClasspath")
    val version = appVersion
    val moduleIndex = desktopModuleIndexUrl
    val seededAddonUrl = defaultAddonUrl
    val seededAddonKeys = defaultAddonKeysRaw
    val lastfmKey = lastfmApiKey
    val lastfmSharedSecret = lastfmSecret
    val listenTogether = listenTogetherServer
    val driveClientId = gdriveClientId
    val driveClientSecret = gdriveClientSecret
    val mainClass = composeMainClass
    // Declared, not implied.
    inputs.file(appJar)
    inputs.files(runtime)
    inputs.property("version", version)
    inputs.property("moduleIndex", moduleIndex)
    inputs.property("defaultAddonHash", "$seededAddonUrl|$seededAddonKeys".hashCode())
    inputs.property("lastfm", lastfmKey.isNotBlank())
    inputs.property("listenTogether", listenTogether.isNotBlank())
    inputs.property("gdrive", driveClientId.isNotBlank())
    inputs.property("mainClass", mainClass)
    outputs.dir(stage)
    doLast {
        val target = stage.get().asFile
        val lib = File(target, "lib")
        lib.deleteRecursively()
        lib.mkdirs()

        // Named by coordinate rather than by file name, trimming foreign-OS/arch natives cleanly.
        runtime.get().incoming.artifacts.artifacts.forEach { artifact ->
            val id = artifact.id.componentIdentifier
            val group = (id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.group
            val name = if (group.isNullOrBlank()) artifact.file.name else "$group.${artifact.file.name}"
            copyRuntimeJarSlimmed(artifact.file, File(lib, name), targetOs, isArm64)
        }
        appJar.get().asFile.copyTo(File(lib, "bitchord-app.jar"), overwrite = true)

        // `lib\*` rather than a spelled-out classpath: the wildcard is what keeps this working when
        // a dependency is added, and the JVM is what expands it.
        File(target, "BitChord.bat").writeText(
            buildString {
                appendLine("@echo off")
                appendLine("setlocal")
                appendLine("rem BitChord, portable. Needs a Java 21+ runtime on PATH or in JAVA_HOME.")
                appendLine("set \"HERE=%~dp0\"")
                appendLine("set \"RUNNER=java\"")
                appendLine("if defined JAVA_HOME set \"RUNNER=%JAVA_HOME%\\bin\\java\"")
                appendLine("set \"JVM_PROFILE_FLAGS=-Xms64m -Xmx512m -XX:+UseG1GC -XX:MaxGCPauseMillis=25 -Xshare:auto\"")
                appendLine("set \"PROFILE_FILE=%LOCALAPPDATA%\\bitchord\\jvm-profile.flags\"")
                appendLine("if exist \"%PROFILE_FILE%\" (")
                appendLine("    set /p CUSTOM_FLAGS=<\"%PROFILE_FILE%\"")
                appendLine("    if defined CUSTOM_FLAGS set \"JVM_PROFILE_FLAGS=%CUSTOM_FLAGS%\"")
                appendLine(")")
                append("\"%RUNNER%\" %JVM_PROFILE_FLAGS% -Dbitchord.version=$version")
                if (moduleIndex.isNotBlank()) append(" -Dbitchord.module.index=$moduleIndex")
                if (seededAddonUrl.isNotBlank()) append(" -Dbitchord.addon.url=$seededAddonUrl")
                if (seededAddonKeys.isNotBlank()) append(" \"-Dbitchord.addon.keys=$seededAddonKeys\"")
                if (lastfmKey.isNotBlank() && lastfmSharedSecret.isNotBlank()) {
                    append(" -Dbitchord.lastfm.key=$lastfmKey -Dbitchord.lastfm.secret=$lastfmSharedSecret")
                }
                if (listenTogether.isNotBlank()) {
                    append(" -Dbitchord.listentogether.server=$listenTogether")
                }
                if (driveClientId.isNotBlank()) {
                    append(" -Dbitchord.gdrive.clientId=$driveClientId")
                    if (driveClientSecret.isNotBlank()) {
                        append(" -Dbitchord.gdrive.clientSecret=$driveClientSecret")
                    }
                }
                appendLine(" -cp \"%HERE%lib\\*\" $mainClass %*")
                appendLine("endlocal")
            },
        )

        // Silent launcher for Windows (runs without persistent command prompt window)
        File(target, "BitChord.vbs").writeText(
            "CreateObject(\"Wscript.Shell\").Run \"\"\"\" & CreateObject(\"Scripting.FileSystemObject\").GetParentFolderName(WScript.ScriptFullName) & \"\\BitChord.bat\"\"\", 0, False\r\n"
        )
        project.file("packaging/icons/AppIcon.ico").takeIf { it.isFile }?.copyTo(File(target, "BitChord.ico"), overwrite = true)

        // Bundle party-server executable for Windows Listen Together if compiled
        rootProject.file("backend/party-server.exe").takeIf { it.isFile }?.copyTo(File(target, "party-server.exe"), overwrite = true)

        // What "it builds" is not the same as "it runs", and the difference is exactly what shipped
        // a broken archive.
        val jars = lib.listFiles { file: File -> file.name.endsWith(".jar") }.orEmpty()
        fun holds(entry: String) = jars.any { jar ->
            ZipFile(jar).use { zip -> zip.getEntry(entry) != null }
        }
        val problems = buildList {
            if (!holds("com/music/bitchord/desktop/MainKt.class")) {
                add("the BitChord desktop entry point is missing")
            }
            if (!holds("androidx/compose/runtime/Composer.class")) {
                add("the Compose runtime is missing")
            }
            if (jars.none { it.name.contains("skiko-awt-runtime-windows") }) {
                add("the Windows Skiko renderer is missing")
            }
            if (jars.any { it.name.contains("skiko-awt-runtime-linux") }) {
                add("a Linux Skiko renderer is in a Windows archive")
            }
            if (!holds("org/bytedeco/ffmpeg/windows-x86_64/avformat.dll") &&
                jars.none { it.name.contains("ffmpeg") && it.name.contains("windows-x86_64") }
            ) {
                add("the Windows FFmpeg natives are missing")
            }
        }
        check(problems.isEmpty()) { "windowsPortable: " + problems.joinToString("; ") }

        val analyser = File(analysisNativeDir.get().asFile, "bitchord_analysis.dll").isFile
        logger.lifecycle(
            if (analyser) {
                "windowsPortable: verified — Compose runtime, Windows renderer, Windows FFmpeg, Automix analyser."
            } else {
                "windowsPortable: verified, but no bitchord_analysis.dll — Automix will not run in this archive. " +
                    "Rebuild with: nix-shell -p cmake pkgsCross.mingwW64.buildPackages.gcc"
            },
        )
    }
}

val windowsPortable by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Zips the portable Windows folder for copying to a Windows machine."
    dependsOn(windowsPortableAssemble)
    from(windowsPortableDir)
    archiveFileName.set("BitChord-$appVersion-windows-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    doLast { logger.lifecycle("windowsPortable: ${archiveFile.get().asFile.absolutePath}") }
}

fun findInnoSetupCompiler(): File? {
    val onPath = findOnPath("iscc") ?: findOnPath("ISCC")
    if (onPath != null) return onPath
    val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
    val progFiles = System.getenv("ProgramFiles").orEmpty()
    val progFilesX86 = System.getenv("ProgramFiles(x86)").orEmpty()
    val candidates = buildList {
        if (progFilesX86.isNotBlank()) add(File(progFilesX86, "Inno Setup 6\\ISCC.exe"))
        if (progFiles.isNotBlank()) add(File(progFiles, "Inno Setup 6\\ISCC.exe"))
        if (localAppData.isNotBlank()) add(File(localAppData, "Programs\\Inno Setup 6\\ISCC.exe"))
        add(File("C:\\Program Files (x86)\\Inno Setup 6\\ISCC.exe"))
        add(File("C:\\Program Files\\Inno Setup 6\\ISCC.exe"))
    }
    return candidates.firstOrNull { it.isFile }
}

val packageWindowsInstaller by tasks.registering {
    group = "distribution"
    description = "Packages BitChord Windows Setup EXE via Inno Setup (supports custom path, terms agreement, and auto-overwrite)."
    dependsOn("createDistributable")
    onlyIf { targetOs == "windows" && hostIsWindows }

    val version = appVersion
    val numericVersion = "$nativePackageVersion.0"
    val issFile = project.file("packaging/windows/BitChord.iss")
    val iconFile = project.file("packaging/icons/AppIcon.ico")
    val appDir = layout.buildDirectory.dir("compose/binaries/main/app/BitChord")
    val outDir = layout.buildDirectory.dir("distributions")

    inputs.file(issFile)
    inputs.file(project.file("packaging/windows/about-install.txt"))
    inputs.file(project.file("packaging/windows/terms-and-privacy.txt"))
    inputs.file(iconFile)
    inputs.property("version", version)
    inputs.property("numericVersion", numericVersion)
    outputs.file(outDir.map { it.file("BitChord-$version.exe") })

    doLast {
        val source = appDir.get().asFile
        check(File(source, "BitChord.exe").isFile) {
            "Windows application binary not found in ${source.absolutePath}"
        }
        rootProject.file("backend/party-server.exe")
            .takeIf { it.isFile }
            ?.copyTo(File(source, "party-server.exe"), overwrite = true)

        val iscc = findInnoSetupCompiler()
            ?: error("Inno Setup 6 compiler (ISCC.exe) not found. Install Inno Setup 6 or add ISCC.exe to PATH.")

        val output = outDir.get().asFile.apply { mkdirs() }
        logger.lifecycle("Packaging Windows Setup EXE with ${iscc.absolutePath}...")
        val proc = ProcessBuilder(
            iscc.absolutePath,
            "/DAppVersion=$version",
            "/DNumericVersion=$numericVersion",
            "/DSourceDir=${source.absolutePath}",
            "/DOutputDir=${output.absolutePath}",
            "/DIconFile=${iconFile.absolutePath}",
            issFile.absolutePath,
        ).redirectErrorStream(true).start()

        val isccLog = proc.inputStream.bufferedReader().readText()
        if (isccLog.isNotBlank()) {
            logger.lifecycle(isccLog.trimEnd())
        }
        val exitCode = proc.waitFor()
        check(exitCode == 0) { "Inno Setup compilation failed with exit code $exitCode" }
        val installerFile = File(output, "BitChord-$version.exe")
        check(installerFile.isFile) { "Expected Windows installer missing: ${installerFile.absolutePath}" }
        logger.lifecycle("Windows installer created: ${installerFile.absolutePath}")
    }
}

val packageAppImage by tasks.registering {
    group = "distribution"
    description = "Packages BitChord as a universal Linux AppImage."
    dependsOn("createDistributable")
    onlyIf { targetOs == "linux" }

    doLast {
        val appDir = layout.buildDirectory.dir("compose/binaries/main/app/BitChord").get().asFile
        check(File(appDir, "bin/BitChord").canExecute()) { "Linux launcher not found in ${appDir.absolutePath}" }

        val outDir = layout.buildDirectory.dir("distributions").get().asFile.apply { mkdirs() }
        val outFile = File(outDir, "BitChord-$appVersion-x86_64.AppImage")

        val systemTool = listOf("appimagetool", "/usr/bin/appimagetool", "/usr/local/bin/appimagetool")
            .firstOrNull { File(it).canExecute() }
            ?: runCatching {
                val proc = ProcessBuilder("which", "appimagetool").start()
                if (proc.waitFor() == 0) proc.inputStream.bufferedReader().readText().trim() else null
            }.getOrNull()?.takeIf { it.isNotBlank() && File(it).canExecute() }

        val toolFile: File = if (systemTool != null) {
            File(systemTool)
        } else {
            val toolDir = layout.buildDirectory.dir("tools").get().asFile.apply { mkdirs() }
            val downloadedTool = File(toolDir, "appimagetool")
            if (!downloadedTool.canExecute()) {
                logger.lifecycle("appimagetool not found in PATH. Downloading appimagetool to ${downloadedTool.absolutePath}...")
                val url = URI.create("https://github.com/AppImage/AppImageKit/releases/download/continuous/appimagetool-x86_64.AppImage").toURL()
                val bytes = url.readBytes()
                downloadedTool.writeBytes(bytes)
                downloadedTool.setExecutable(true)
            }
            downloadedTool
        }

        val script = project.file("packaging/appimage.sh")
        script.setExecutable(true)

        logger.lifecycle("Packaging AppImage with ${toolFile.absolutePath}...")
        val proc = ProcessBuilder(
            script.absolutePath,
            appDir.absolutePath,
            outFile.absolutePath,
            toolFile.absolutePath,
        ).inheritIO().start()

        val exitCode = proc.waitFor()
        check(exitCode == 0) { "AppImage packaging failed with exit code $exitCode" }
        logger.lifecycle("AppImage created: ${outFile.absolutePath}")
    }
}

val packageArchPkg by tasks.registering {
    group = "distribution"
    description = "Packages BitChord as a native Arch Linux .pkg.tar.zst package."
    dependsOn("createDistributable")
    onlyIf { targetOs == "linux" }

    doLast {
        val appDir = layout.buildDirectory.dir("compose/binaries/main/app/BitChord").get().asFile
        check(File(appDir, "bin/BitChord").canExecute()) { "Linux launcher not found in ${appDir.absolutePath}" }

        val archVer = Regex("""-([A-Za-z]+)\.?([0-9]*)""")
            .replace(appVersion.removePrefix("v")) { m -> m.groupValues[1] + m.groupValues[2] }
            .replace('-', '_')
        val outDir = layout.buildDirectory.dir("distributions").get().asFile.apply { mkdirs() }
        val outFile = File(outDir, "bitchord-$archVer-1-x86_64.pkg.tar.zst")

        val script = project.file("packaging/arch/build-arch-pkg.sh")
        script.setExecutable(true)

        logger.lifecycle("Packaging Arch Linux package (${outFile.name})...")
        val proc = ProcessBuilder(
            script.absolutePath,
            appDir.absolutePath,
            outFile.absolutePath,
            appVersion,
        ).inheritIO().start()

        val exitCode = proc.waitFor()
        check(exitCode == 0) { "Arch package build failed with exit code $exitCode" }
        logger.lifecycle("Arch package created: ${outFile.absolutePath}")
    }
}

val composeMainClass = "com.music.bitchord.desktop.MainKt"

compose.desktop {
    application {
        javaHome = javaToolchains.launcherFor(java.toolchain).map {
            it.metadata.installationPath.asFile.absolutePath
        }.get()
        mainClass = composeMainClass
        jvmArgs("-Xms64m", "-Xmx512m")
        jvmArgs(
            "-XX:+UseG1GC",
            "-XX:MaxGCPauseMillis=25",
            "-Xshare:auto",
        )
        jvmArgs("-Dbitchord.version=$appVersion")
        if (desktopModuleIndexUrl.isNotBlank()) {
            jvmArgs("-Dbitchord.module.index=$desktopModuleIndexUrl")
        }
        if (defaultAddonUrl.isNotBlank()) {
            jvmArgs("-Dbitchord.addon.url=$defaultAddonUrl")
        }
        if (defaultAddonKeysRaw.isNotBlank()) {
            jvmArgs("-Dbitchord.addon.keys=$defaultAddonKeysRaw")
        }
        if (lastfmApiKey.isNotBlank() && lastfmSecret.isNotBlank()) {
            jvmArgs("-Dbitchord.lastfm.key=$lastfmApiKey", "-Dbitchord.lastfm.secret=$lastfmSecret")
        }
        if (listenTogetherServer.isNotBlank()) {
            jvmArgs("-Dbitchord.listentogether.server=$listenTogetherServer")
        }
        if (gdriveClientId.isNotBlank()) {
            jvmArgs("-Dbitchord.gdrive.clientId=$gdriveClientId")
            if (gdriveClientSecret.isNotBlank()) {
                jvmArgs("-Dbitchord.gdrive.clientSecret=$gdriveClientSecret")
            }
        }

        buildTypes.release.proguard {
            isEnabled.set(false)
            obfuscate.set(false)
            optimize.set(false)
            configurationFiles.from(project.file("packaging/proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(
                TargetFormat.Dmg,
                TargetFormat.Pkg,
                TargetFormat.Exe,
                TargetFormat.Msi,
                TargetFormat.Deb,
                TargetFormat.Rpm,
            )
            packageName = "BitChord"
            packageVersion = nativePackageVersion
            description = if (targetOs == "windows") "BitChord" else "Aesthetic YouTube Music client"
            vendor = "BitChord contributors"
            copyright = "Copyright © 2026 BitChord contributors"

            modules(
                "java.base",
                "java.desktop",
                "java.instrument",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "java.scripting",
                "java.sql",
                "java.xml",
                "jdk.crypto.ec",
                "jdk.dynalink",
                // DesktopDriveAuth's loopback OAuth callback uses com.sun.net.httpserver.HttpServer.
                "jdk.httpserver",
                // JavaFX WebEngine returns JavaScript objects through netscape.javascript.JSObject.
                // Without this module the slim production runtime crashes in twkExecuteScript,
                // while development runs work because the full JDK already contains it.
                "jdk.jsobject",
                "jdk.localedata",
                "jdk.security.auth",
                "jdk.unsupported",
                "jdk.zipfs",
            )

            macOS {
                iconFile.set(project.file("packaging/icons/AppIcon.icns"))
                bundleID = "com.music.bitchord"
                appCategory = "public.app-category.music"
                dockName = "BitChord"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSRequiresAquaSystemAppearance</key>
                        <false/>
                    """.trimIndent()
                }
            }

            linux {
                iconFile.set(project.file("packaging/icons/AppIcon.png"))
                menuGroup = "Audio"
                appCategory = "AudioVideo;Audio;Player"
                debMaintainer = "efzynx <efzynx@users.noreply.github.com>"
                rpmLicenseType = "GPL-3.0"
            }

            windows {
                iconFile.set(project.file("packaging/icons/AppIcon.ico"))
                upgradeUuid = "8f3c1d24-6a2b-4f5e-9c17-2b8d54e0a913"
                menuGroup = "BitChord"
                shortcut = true
                dirChooser = true
                perUserInstall = true
            }
        }
    }

}

// Route standard jpackage distributable/installer tasks through stripped single-target runtime JARs.
afterEvaluate {
    val mainJarFile = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val slimRuntimeTree = project.fileTree(slimRuntimeOutDir) {
        include("*.jar")
        builtBy(prepareSlimRuntimeJars)
    }
    tasks.withType<AbstractJPackageTask>().configureEach {
        if (!name.contains("Release", ignoreCase = true)) {
            dependsOn(prepareSlimRuntimeJars)
            files.setFrom(mainJarFile, slimRuntimeTree)
        }
    }
}

// Allow `./gradlew :desktopApp:run` to honor the user's saved Memory & GC profile without
// baking local preferences into distributable `BitChord.cfg` packages.
tasks.matching { it.name == "run" || it.name == "runDistributable" }.configureEach {
    if (this is JavaExec) {
        val dataDir = if (hostIsWindows) {
            val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                ?: System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}\\AppData\\Local"
            file("$localAppData\\bitchord")
        } else {
            val xdgData = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}/.local/share"
            file("$xdgData/bitchord")
        }
        val profileFlagsFile = file("${dataDir.absolutePath}/jvm-profile.flags")
        doFirst {
            if (profileFlagsFile.isFile) {
                val customFlags = profileFlagsFile.readText(Charsets.UTF_8)
                    .trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }
                if (customFlags.isNotEmpty()) {
                    val filtered = jvmArgs.orEmpty().filterNot { arg ->
                        arg.startsWith("-Xms") ||
                            arg.startsWith("-Xmx") ||
                            arg.startsWith("-XX:+Use") ||
                            arg.startsWith("-XX:G1PeriodicGC")
                    }
                    jvmArgs = filtered + customFlags
                }
            }
        }
    }
}
