package com.music.bitchord.desktop

import com.music.bitchord.data.TrackLog
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The few lines a resolve has to say about itself. */
internal object DesktopTrackLog {

    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    /** `%LOCALAPPDATA%\bitchord\desktop.log` on Windows; `$XDG_STATE_HOME/bitchord/desktop.log` elsewhere. */
    private val file: Path? by lazy {
        runCatching {
            val directory = if (DesktopPlatform.isWindows) {
                DesktopLocalMetadata.defaultDataDirectory()
            } else {
                val state = System.getenv("XDG_STATE_HOME")?.takeIf { it.isNotBlank() }
                    ?: "${System.getProperty("user.home")}/.local/state"
                Path.of(state, "bitchord")
            }
            Files.createDirectories(directory)
            directory.resolve("desktop.log")
        }.getOrNull()
    }

    internal fun logFilePath(): Path? = file

    fun log(line: String, mirrorToTrackLog: Boolean = true) {
        val redactedAddon = DesktopAddonClient.redactUrlsInText(line)
        val safe = TrackLog.redact(redactedAddon)
        if (mirrorToTrackLog) {
            TrackLog.recordDesktop(safe)
        }
        val stamped = "${LocalTime.now().format(clock)}  $safe"
        println("BitChord: $stamped")
        val target = file ?: return
        runCatching {
            Files.writeString(
                target,
                stamped + System.lineSeparator(),
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND,
            )
        }
    }
}
