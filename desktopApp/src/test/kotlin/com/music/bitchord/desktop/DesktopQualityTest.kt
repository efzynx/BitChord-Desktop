package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopQualityTest {

    @Test
    fun aRungDecidesWhichKindsOfSourceMayAnswer() {
        // AUTO permits every source kind and steps down automatically when needed.
        DesktopSourceKind.entries.forEach {
            assertTrue(DesktopAudioQuality.AUTO.permits(it), it.name)
        }
        // Strict LOSSLESS permits only lossless-capable sources (no JioSaavn/YouTube fallback).
        assertTrue(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.ADDON))
        assertTrue(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.CUSTOM_MODULE))
        assertFalse(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.JIOSAAVN))
        assertFalse(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.YOUTUBE))
        // Strict HIGH permits JioSaavn only (no lossless addons and no YouTube fallback).
        assertFalse(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.ADDON))
        assertFalse(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.CUSTOM_MODULE))
        assertTrue(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.JIOSAAVN))
        assertFalse(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.YOUTUBE))
        // The lower rungs are YouTube's own ladder and nothing else.
        listOf(DesktopAudioQuality.MEDIUM, DesktopAudioQuality.LOW).forEach { rung ->
            assertFalse(rung.permits(DesktopSourceKind.ADDON), rung.name)
            assertFalse(rung.permits(DesktopSourceKind.JIOSAAVN), rung.name)
            assertTrue(rung.permits(DesktopSourceKind.YOUTUBE), rung.name)
        }
    }

    @Test
    fun youtubeAnswersOnAutoAndYouTubeRungsOnly() {
        assertTrue(DesktopAudioQuality.AUTO.permits(DesktopSourceKind.YOUTUBE))
        assertTrue(DesktopAudioQuality.MEDIUM.permits(DesktopSourceKind.YOUTUBE))
        assertTrue(DesktopAudioQuality.LOW.permits(DesktopSourceKind.YOUTUBE))
        assertFalse(DesktopAudioQuality.LOSSLESS.permits(DesktopSourceKind.YOUTUBE))
        assertFalse(DesktopAudioQuality.HIGH.permits(DesktopSourceKind.YOUTUBE))
    }

    @Test
    fun onlyTheLowestRungIsActuallyABitrateCap() {
        assertEquals(64, DesktopAudioQuality.LOW.maxKbps)
        listOf(DesktopAudioQuality.MEDIUM, DesktopAudioQuality.HIGH, DesktopAudioQuality.LOSSLESS, DesktopAudioQuality.AUTO)
            .forEach { assertEquals(Int.MAX_VALUE, it.maxKbps, it.name) }
    }

    @Test
    fun anOlderBuildsCeilingIsMigratedRatherThanReinterpreted() {
        // Three-rung builds had no source gating, so their "HIGH" meant "best available from
        // anything" — this model's AUTO.
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored("HIGH", hasFourRungs = false))
        assertEquals(DesktopAudioQuality.MEDIUM, DesktopAudioQuality.stored("MEDIUM", hasFourRungs = false))
        assertEquals(DesktopAudioQuality.LOW, DesktopAudioQuality.stored("LOW", hasFourRungs = false))
        // Once the four/five rungs have been seen, a stored HIGH is a real choice.
        assertEquals(DesktopAudioQuality.HIGH, DesktopAudioQuality.stored("HIGH", hasFourRungs = true))
    }

    @Test
    fun anUnsetOrUnreadableCeilingDefaultsToAuto() {
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored(null, hasFourRungs = true))
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored("", hasFourRungs = true))
        assertEquals(DesktopAudioQuality.AUTO, DesktopAudioQuality.stored("nonsense", hasFourRungs = true))
        // The download rungs' spelling, in case one was ever written here.
        assertEquals(DesktopAudioQuality.MEDIUM, DesktopAudioQuality.stored("STANDARD", hasFourRungs = true))
    }
}
