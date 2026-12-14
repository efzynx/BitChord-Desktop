package com.music.bitchord.desktop

import org.bytedeco.ffmpeg.avformat.AVFormatContext
import org.bytedeco.ffmpeg.avformat.AVIOContext
import org.bytedeco.ffmpeg.avformat.AVInputFormat
import org.bytedeco.ffmpeg.avformat.AVOutputFormat
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.global.avcodec.av_packet_alloc
import org.bytedeco.ffmpeg.global.avcodec.av_packet_free
import org.bytedeco.ffmpeg.global.avcodec.av_packet_rescale_ts
import org.bytedeco.ffmpeg.global.avcodec.av_packet_unref
import org.bytedeco.ffmpeg.global.avcodec.avcodec_get_name
import org.bytedeco.ffmpeg.global.avcodec.avcodec_parameters_copy
import org.bytedeco.ffmpeg.global.avformat.AVFMT_NOFILE
import org.bytedeco.ffmpeg.global.avformat.AVIO_FLAG_WRITE
import org.bytedeco.ffmpeg.global.avformat.av_find_best_stream
import org.bytedeco.ffmpeg.global.avformat.av_interleaved_write_frame
import org.bytedeco.ffmpeg.global.avformat.av_read_frame
import org.bytedeco.ffmpeg.global.avformat.av_write_trailer
import org.bytedeco.ffmpeg.global.avformat.avformat_alloc_context
import org.bytedeco.ffmpeg.global.avformat.avformat_alloc_output_context2
import org.bytedeco.ffmpeg.global.avformat.avformat_close_input
import org.bytedeco.ffmpeg.global.avformat.avformat_find_stream_info
import org.bytedeco.ffmpeg.global.avformat.avformat_free_context
import org.bytedeco.ffmpeg.global.avformat.avformat_new_stream
import org.bytedeco.ffmpeg.global.avformat.avformat_open_input
import org.bytedeco.ffmpeg.global.avformat.avformat_write_header
import org.bytedeco.ffmpeg.global.avformat.avio_closep
import org.bytedeco.ffmpeg.global.avformat.avio_open
import org.bytedeco.ffmpeg.global.avutil.AVMEDIA_TYPE_AUDIO
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/**
 * Normalizes downloaded audio containers without re-encoding (`-c:a copy`) when a provider
 * delivers lossless FLAC wrapped inside MP4/fMP4 (`.m4a`) or YouTube Opus inside `.webm`, so
 * downloaded files carry the standard `.flac` / `.opus` container and full metadata tags.
 */
internal object DesktopContainerRemuxer {

    fun normalizeContainer(
        target: Path,
        streamFormat: DesktopStreamFormat? = null,
    ): Path {
        if (!Files.isRegularFile(target) || runCatching { Files.size(target) <= 0L }.getOrDefault(true)) {
            return target
        }
        val ext = target.extension.lowercase(Locale.ROOT)
        val stem = target.nameWithoutExtension

        if ((ext == "m4a" || ext == "mp4") && startsWithFlacSignature(target)) {
            val flacTarget = target.resolveSibling("$stem.flac")
            moveReplace(target, flacTarget)
            return flacTarget
        }

        val shouldInspect = ext in setOf("m4a", "mp4", "webm", "mkv")
        if (!shouldInspect) return target

        val (muxerFormat, newExt) = detectTargetFormat(target, ext, streamFormat) ?: return target
        val tempOut = target.resolveSibling(".$stem.remux.$newExt")
        val finalOut = target.resolveSibling("$stem.$newExt")
        val ok = remuxAudioCopy(target, tempOut, muxerFormat)
        if (!ok || !Files.isRegularFile(tempOut) || runCatching { Files.size(tempOut) <= 0L }.getOrDefault(true)) {
            runCatching { Files.deleteIfExists(tempOut) }
            return target
        }
        moveReplace(tempOut, finalOut)
        if (finalOut != target) {
            runCatching { Files.deleteIfExists(target) }
        }
        DesktopTrackLog.log("remuxed '${target.fileName}' -> '${finalOut.fileName}' ($muxerFormat)")
        return finalOut
    }

    /**
     * Converts or remuxes [source] to [destination] using the bundled FFmpeg libraries.
     * Primarily invoked by native BYO extensions via `ffmpeg.convert(...)` for fMP4 / encrypted
     * containers without spawning external processes.
     */
    fun convertAudio(
        source: Path,
        destination: Path,
        format: String,
        codec: String = "",
        bitrateKbps: Int = 0,
    ): Boolean {
        if (!Files.isRegularFile(source) || runCatching { Files.size(source) <= 0L }.getOrDefault(true)) {
            return false
        }
        val cleanFormat = format.trim().trimStart('.').lowercase(Locale.ROOT)
            .ifBlank { destination.extension.lowercase(Locale.ROOT) }
        val muxerFormat = when (cleanFormat) {
            "m4a" -> "ipod"
            "aac" -> "adts"
            else -> cleanFormat
        }
        val requestedCodec = codec.trim().lowercase(Locale.ROOT)
        val probedCodec = probeAudioCodecName(source).orEmpty()
        val compatible = requestedCodec.isBlank() ||
            requestedCodec == probedCodec ||
            (cleanFormat == "m4a" && probedCodec in setOf("aac", "alac", "flac", "eac3", "ac3", "ac4"))
        if (!compatible && bitrateKbps >= 0) {
            DesktopTrackLog.log("container convert note: requested codec=$requestedCodec on $probedCodec input; attempting container remux to $cleanFormat")
        }
        destination.parent?.let { runCatching { Files.createDirectories(it) } }
        val tempOut = destination.resolveSibling(".${destination.fileName}.conv.${cleanFormat.ifBlank { "tmp" }}")
        val ok = remuxAudioCopy(source, tempOut, muxerFormat)
        if (!ok || !Files.isRegularFile(tempOut) || runCatching { Files.size(tempOut) <= 0L }.getOrDefault(true)) {
            runCatching { Files.deleteIfExists(tempOut) }
            return false
        }
        moveReplace(tempOut, destination)
        return Files.isRegularFile(destination) && runCatching { Files.size(destination) > 0L }.getOrDefault(false)
    }

    private fun startsWithFlacSignature(path: Path): Boolean = runCatching {
        val header = ByteArray(4)
        Files.newInputStream(path).use { input ->
            if (input.read(header) < 4) return false
        }
        header[0] == 'f'.code.toByte() &&
            header[1] == 'L'.code.toByte() &&
            header[2] == 'a'.code.toByte() &&
            header[3] == 'C'.code.toByte()
    }.getOrDefault(false)

    private fun detectTargetFormat(
        source: Path,
        ext: String,
        streamFormat: DesktopStreamFormat?,
    ): Pair<String, String>? {
        val probedCodec = probeAudioCodecName(source)
            ?: streamFormat?.codec?.substringAfterLast('/')?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        return when {
            (ext == "m4a" || ext == "mp4") && probedCodec == "flac" -> "flac" to "flac"
            (ext == "webm" || ext == "mkv") && probedCodec == "opus" -> "opus" to "opus"
            (ext == "webm" || ext == "mkv") && probedCodec == "vorbis" -> "ogg" to "ogg"
            (ext == "webm" || ext == "mkv") && probedCodec == "aac" -> "ipod" to "m4a"
            else -> null
        }
    }

    private fun probeAudioCodecName(path: Path): String? {
        var inCtx: AVFormatContext? = avformat_alloc_context()
        var opened = false
        try {
            val ctx = inCtx ?: return null
            if (avformat_open_input(ctx, path.toAbsolutePath().toString(), null as AVInputFormat?, null as AVDictionary?) < 0) {
                inCtx = null
                return null
            }
            opened = true
            if (avformat_find_stream_info(ctx, null as AVDictionary?) < 0) return null
            val idx = av_find_best_stream(ctx, AVMEDIA_TYPE_AUDIO, -1, -1, null as org.bytedeco.ffmpeg.avcodec.AVCodec?, 0)
            if (idx < 0) return null
            val codecpar = ctx.streams(idx)?.codecpar() ?: return null
            return avcodec_get_name(codecpar.codec_id())?.string?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank)
        } finally {
            if (opened && inCtx != null) {
                avformat_close_input(inCtx)
            } else if (inCtx != null) {
                avformat_free_context(inCtx)
            }
        }
    }

    internal fun remuxAudioCopy(source: Path, destination: Path, muxerFormat: String): Boolean {
        var inCtx: AVFormatContext? = avformat_alloc_context()
        var inOpened = false
        val outCtx = AVFormatContext(null)
        var outAllocated = false
        var outIoOpened = false
        val pkt = av_packet_alloc()
        try {
            val input = inCtx ?: return false
            if (avformat_open_input(input, source.toAbsolutePath().toString(), null as AVInputFormat?, null as AVDictionary?) < 0) {
                inCtx = null
                return false
            }
            inOpened = true
            if (avformat_find_stream_info(input, null as AVDictionary?) < 0) return false
            val audioIndex = av_find_best_stream(input, AVMEDIA_TYPE_AUDIO, -1, -1, null as org.bytedeco.ffmpeg.avcodec.AVCodec?, 0)
            if (audioIndex < 0) return false
            val inStream = input.streams(audioIndex) ?: return false

            val destString = destination.toAbsolutePath().toString()
            if (avformat_alloc_output_context2(outCtx, null as AVOutputFormat?, muxerFormat, destString) < 0 || outCtx.isNull) {
                return false
            }
            outAllocated = true

            val outStream = avformat_new_stream(outCtx, null as org.bytedeco.ffmpeg.avcodec.AVCodec?)
                ?: return false
            if (avcodec_parameters_copy(outStream.codecpar(), inStream.codecpar()) < 0) return false
            outStream.codecpar().codec_tag(0)
            outStream.time_base(inStream.time_base())

            if ((outCtx.oformat().flags() and AVFMT_NOFILE) == 0) {
                val pb = AVIOContext(null)
                if (avio_open(pb, destString, AVIO_FLAG_WRITE) < 0) return false
                outCtx.pb(pb)
                outIoOpened = true
            }
            if (avformat_write_header(outCtx, null as AVDictionary?) < 0) return false

            var wrotePacket = false
            while (av_read_frame(input, pkt) >= 0) {
                try {
                    if (pkt.stream_index() == audioIndex) {
                        av_packet_rescale_ts(pkt, inStream.time_base(), outStream.time_base())
                        pkt.stream_index(outStream.index())
                        pkt.pos(-1L)
                        if (av_interleaved_write_frame(outCtx, pkt) < 0) return false
                        wrotePacket = true
                    }
                } finally {
                    av_packet_unref(pkt)
                }
            }
            if (!wrotePacket) return false
            return av_write_trailer(outCtx) >= 0
        } catch (err: Throwable) {
            DesktopTrackLog.log("container remux failed for '${source.fileName}': ${err.message}")
            return false
        } finally {
            if (pkt != null && !pkt.isNull) av_packet_free(pkt)
            if (outIoOpened && outCtx.pb() != null && !outCtx.pb().isNull) {
                avio_closep(outCtx.pb())
            }
            if (outAllocated && !outCtx.isNull) {
                avformat_free_context(outCtx)
            }
            if (inOpened && inCtx != null) {
                avformat_close_input(inCtx)
            } else if (inCtx != null) {
                avformat_free_context(inCtx)
            }
        }
    }

    private fun moveReplace(from: Path, to: Path) {
        runCatching {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.getOrElse {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
