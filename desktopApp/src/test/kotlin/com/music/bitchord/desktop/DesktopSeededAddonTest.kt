package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DesktopSeededAddonTest {

    @Test
    fun `resolveUrl falls back to default Monochrome domain and normalizes trailing segments`() {
        assertEquals("BitChord Desktop (Monochrome)", DesktopSeededAddon.DEFAULT_LABEL)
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
    fun `multi-key entries rotate automatically by expiry date and report expired when all pass`() {
        val entries = DesktopSeededAddon.parseKeys("key_dec@2026-12-31,key_jan@2027-01-31")
        assertEquals(2, entries.size)

        // Valid on Dec 7 and on the Dec 31 expiry date itself -> uses key_dec.
        assertEquals(
            "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key_dec",
            DesktopSeededAddon.resolveEndpoint(DesktopSeededAddon.DEFAULT_BASE_URL, entries, LocalDate.of(2026, 12, 7)),
        )
        assertFalse(DesktopSeededAddon.isExpiredFor(entries, LocalDate.of(2026, 12, 31)))
        assertEquals(
            "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key_dec",
            DesktopSeededAddon.resolveEndpoint(DesktopSeededAddon.DEFAULT_BASE_URL, entries, LocalDate.of(2026, 12, 31)),
        )

        // On Jan 1, 2027 -> automatically rotates to key_jan.
        assertFalse(DesktopSeededAddon.isExpiredFor(entries, LocalDate.of(2027, 1, 1)))
        assertEquals(
            "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id/key_jan",
            DesktopSeededAddon.resolveEndpoint(DesktopSeededAddon.DEFAULT_BASE_URL, entries, LocalDate.of(2027, 1, 1)),
        )

        // On Feb 1, 2027 -> all keys expired.
        assertTrue(DesktopSeededAddon.isExpiredFor(entries, LocalDate.of(2027, 2, 1)))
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
        assertEquals("BitChord Desktop (Monochrome)", builtIn.displayName)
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
