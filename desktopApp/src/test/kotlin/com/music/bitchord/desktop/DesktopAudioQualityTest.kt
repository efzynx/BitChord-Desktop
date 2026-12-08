package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class DesktopAudioQualityTest {

    @Test
    fun `stored defaults to AUTO and preserves explicit static selections`() {
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored(null, hasFourRungs = true))
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored("", hasFourRungs = false))
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored("AUTO", hasFourRungs = true))
        assertEquals(DesktopAudioQuality.LOSSLESS, DesktopAudioQuality.stored("LOSSLESS", hasFourRungs = true))
        assertEquals(DesktopAudioQuality.HIGH, DesktopAudioQuality.stored("HIGH", hasFourRungs = true))
        assertEquals(DesktopAudioQuality.MEDIUM, DesktopAudioQuality.stored("STANDARD", hasFourRungs = true))
        assertEquals(DesktopAudioQuality.LOW, DesktopAudioQuality.stored("LOW", hasFourRungs = true))
    }

    @Test
    fun `permits enforces strict source tiers while AUTO allows all sources`() {
        for (kind in DesktopSourceKind.entries) {
            assertTrue(DesktopAudioQuality.AUTO.permits(kind))
        }

        assertTrue(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.ADDON))
        assertTrue(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.CUSTOM_MODULE))
        assertFalse(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.JIOSAAVN))
        assertFalse(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.YOUTUBE))

        assertTrue(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.JIOSAAVN))
        assertFalse(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.ADDON))
        assertFalse(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.YOUTUBE))

        assertTrue(DesktopAudioQuality.MEDIUM.permits(DesktopSourceKind.YOUTUBE))
        assertFalse(DesktopAudioQuality.MEDIUM.permits(DesktopSourceKind.JIOSAAVN))
        assertFalse(DesktopAudioQuality.MEDIUM.permits(DesktopSourceKind.ADDON))

        assertTrue(DesktopAudioQuality.LOW.permits(DesktopSourceKind.YOUTUBE))
        assertFalse(DesktopAudioQuality.LOW.permits(DesktopSourceKind.JIOSAAVN))
    }

    @Test
    fun `satisfiesFormat enforces strict codec and bitrate boundaries`() {
        val flac = DesktopStreamFormat(codec = "flac", kbps = 920, sampleRateHz = 44_100, bitDepth = 16)
        val aac320 = DesktopStreamFormat(codec = "aac", kbps = 320, sampleRateHz = 44_100)
        val opus160 = DesktopStreamFormat(codec = "opus", kbps = 160, sampleRateHz = 48_000)
        val opus64 = DesktopStreamFormat(codec = "opus", kbps = 64, sampleRateHz = 48_000)

        assertTrue(DesktopAudioQuality.AUTO.satisfiesFormat(flac))
        assertTrue(DesktopAudioQuality.AUTO.satisfiesFormat(aac320))
        assertTrue(DesktopAudioQuality.AUTO.satisfiesFormat(opus160))
        assertTrue(DesktopAudioQuality.AUTO.satisfiesFormat(opus64))

        assertTrue(DesktopAudioQuality.LOSSLESS.satisfiesFormat(flac))
        assertFalse(DesktopAudioQuality.LOSSLESS.satisfiesFormat(aac320))
        assertFalse(DesktopAudioQuality.LOSSLESS.satisfiesFormat(opus160))

        assertTrue(DesktopAudioQuality.HIGH.satisfiesFormat(aac320))
        assertFalse(DesktopAudioQuality.HIGH.satisfiesFormat(flac))
        assertFalse(DesktopAudioQuality.HIGH.satisfiesFormat(opus160))

        assertTrue(DesktopAudioQuality.MEDIUM.satisfiesFormat(opus160))
        assertFalse(DesktopAudioQuality.MEDIUM.satisfiesFormat(opus64))
        assertFalse(DesktopAudioQuality.MEDIUM.satisfiesFormat(flac))

        assertTrue(DesktopAudioQuality.LOW.satisfiesFormat(opus64))
        assertFalse(DesktopAudioQuality.LOW.satisfiesFormat(opus160))
    }

    @Test
    fun `error formatter distinguishes unstable network from missing strict source`() {
        assertTrue(DesktopPlaybackErrorFormatter.isNetworkFailure(SocketTimeoutException("Read timed out")))
        assertTrue(DesktopPlaybackErrorFormatter.isNetworkFailure(UnknownHostException("example.com")))
        assertTrue(DesktopPlaybackErrorFormatter.isNetworkFailure(IllegalStateException("HTTP 503 temporarily unavailable")))
        assertFalse(DesktopPlaybackErrorFormatter.isNetworkFailure(IllegalStateException("No track matched")))

        val netErr = DesktopPlaybackErrorFormatter.strictFailure(
            DesktopAudioQuality.LOSSLESS,
            SocketTimeoutException("connect timed out"),
        )
        assertEquals(DesktopStrictQualityException.Reason.NETWORK_UNSTABLE, netErr.reason)

        val notFoundErr = DesktopPlaybackErrorFormatter.strictFailure(
            DesktopAudioQuality.LOSSLESS,
            null,
        )
        assertEquals(DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND, notFoundErr.reason)
    }

    @Test
    fun `download-only extensions are excluded from passive streaming playback`() {
        val downloadOnly = DesktopInstalledExtension(
            id = "apple-music",
            displayName = "Apple Music",
            version = "1.0.0",
            description = "",
            extTypes = listOf("metadata_provider", "download_provider"),
            installPath = "/tmp/apple-music",
        )
        val streamCapable = DesktopInstalledExtension(
            id = "stream-ext",
            displayName = "Stream Ext",
            version = "1.0.0",
            description = "",
            extTypes = listOf("stream_provider"),
            installPath = "/tmp/stream-ext",
        )
        assertFalse(DesktopExtensionSource.isStreamCapable(downloadOnly))
        assertTrue(DesktopExtensionSource.isDownloadCapable(downloadOnly))
        assertTrue(DesktopExtensionSource.isStreamCapable(streamCapable))
        assertTrue(DesktopExtensionSource.isDownloadCapable(streamCapable))
    }

    @Test
    fun `quota formatter distinguishes daily-tracks and daily-budget without treating 403 as network error`() {
        val beforeLang = DesktopStrings.language.value
        try {
            DesktopStrings.setLanguage("en")
            val tracksQuota = DesktopAddonQuota("daily-tracks", 3600L, "limit reached")
            val budgetQuota = DesktopAddonQuota("daily-budget", 7200L, "budget reached")

            assertFalse(DesktopPlaybackErrorFormatter.isNetworkFailure(tracksQuota))
            assertFalse(DesktopPlaybackErrorFormatter.isNetworkFailure(budgetQuota))
            assertFalse(DesktopPlaybackErrorFormatter.isNetworkFailure(DesktopAddonException("HTTP 403")))

            val wrappedTracks = DesktopPlaybackErrorFormatter.strictFailure(DesktopAudioQuality.LOSSLESS, tracksQuota)
            assertEquals(DesktopStrictQualityException.Reason.QUOTA_EXCEEDED, wrappedTracks.reason)
            assertEquals(
                "Your daily limit for this source is spent. It resets at 00:00 WIB, or use a key with a higher limit.",
                DesktopPlaybackErrorFormatter.format(wrappedTracks, DesktopAudioQuality.LOSSLESS),
            )
            assertEquals(
                "This source has served its daily transfer budget. Try again tomorrow.",
                DesktopPlaybackErrorFormatter.format(budgetQuota, DesktopAudioQuality.AUTO),
            )
        } finally {
            DesktopStrings.setLanguage(beforeLang)
        }
    }
}
