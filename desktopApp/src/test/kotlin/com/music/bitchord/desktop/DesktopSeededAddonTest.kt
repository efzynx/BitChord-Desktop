package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSeededAddonTest {

    @Test
    fun `resolveUrl falls back to default Monochrome domain and normalizes trailing segments`() {
        assertEquals(
            DesktopSeededAddon.DEFAULT_BASE_URL,
            DesktopSeededAddon.resolveUrl(null),
        )
        assertEquals(
            DesktopSeededAddon.DEFAULT_BASE_URL,
            DesktopSeededAddon.resolveUrl("   "),
        )
        assertEquals(
            "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/secret123",
            DesktopSeededAddon.resolveUrl("https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/secret123/manifest.json"),
        )
    }

    @Test
    fun `ensureBuiltIn seeds enabled non-user-added source and preserves disabled toggle on key rotation`() {
        val initial = listOf(
            DesktopSourceConfig("jiosaavn", DesktopSourceKind.JIOSAAVN, enabled = true),
            DesktopSourceConfig("youtube", DesktopSourceKind.YOUTUBE, enabled = true),
        )
        val seeded = DesktopSeededAddon.ensureBuiltIn(
            stored = initial,
            endpointUrl = "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key-v1",
        ).inSourceOrder()

        val builtIn = seeded.first { it.id == DesktopSeededAddon.SEEDED_ID }
        assertTrue(builtIn.isBuiltInAddon)
        assertFalse(builtIn.isUserAdded)
        assertTrue(builtIn.enabled)
        assertEquals(DesktopSeededAddon.DEFAULT_LABEL, builtIn.displayName)
        assertEquals("https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key-v1", builtIn.baseUrl)

        val storedOff = seeded.map {
            val toggled = if (it.isBuiltInAddon) it.copy(enabled = false) else it
            DesktopSeededAddon.stripUrlForStorage(toggled)
        }
        assertEquals("", storedOff.first { it.isBuiltInAddon }.baseUrl)

        val reloaded = DesktopSeededAddon.ensureBuiltIn(
            stored = storedOff,
            endpointUrl = "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key-v2",
        )
        val rotated = reloaded.first { it.isBuiltInAddon }
        assertFalse(rotated.enabled)
        assertEquals("https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key-v2", rotated.baseUrl)
    }

    @Test
    fun `source order places user addons first then built-in Monochrome then JioSaavn then YouTube`() {
        val userAddon = DesktopSourceConfig(
            id = "user-1",
            kind = DesktopSourceKind.ADDON,
            label = "Custom Addon",
            baseUrl = "https://custom.example.com",
            enabled = true,
        )
        val ordered = DesktopSeededAddon.ensureBuiltIn(
            stored = listOf(
                DesktopSourceConfig("youtube", DesktopSourceKind.YOUTUBE),
                DesktopSourceConfig("jiosaavn", DesktopSourceKind.JIOSAAVN),
                userAddon,
            ),
            endpointUrl = DesktopSeededAddon.DEFAULT_BASE_URL,
        ).inSourceOrder()

        assertEquals(
            listOf("user-1", DesktopSeededAddon.SEEDED_ID, "jiosaavn", "youtube"),
            ordered.map { it.id },
        )
    }

    @Test
    fun `redactUrlsInText hides access key path segments`() {
        val raw = "Request failed for https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/super-secret-key/search?q=test (404)"
        val redacted = DesktopAddonClient.redactUrlsInText(raw)
        assertFalse(redacted.contains("super-secret-key"))
        assertTrue(redacted.contains("https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/***"))
    }
}
