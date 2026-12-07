package com.music.bitchord.desktop

/**
 * Built-in Monochrome addon shipped natively with BitChord Desktop.
 *
 * Behaves like JioSaavn in Settings -> Sources: always present, toggleable on/off,
 * not editable and not removable. The endpoint URL (which may include a path access key)
 * is injected at build time via `-Dbitchord.addon.url` and never written to preferences
 * or exposed in logs/UI.
 */
internal object DesktopSeededAddon {
    private const val PROPERTY = "bitchord.addon.url"
    const val DEFAULT_BASE_URL = "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id"
    const val SEEDED_ID = "bitchord-desktop-addon"
    const val DEFAULT_LABEL = "Monochrome"

    /** Normalized endpoint URL from the build-time system property, or the default host. */
    val url: String = resolveUrl(System.getProperty(PROPERTY))

    internal fun resolveUrl(propertyValue: String?): String =
        DesktopAddonClient.normalizeBase(
            propertyValue?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL,
        )

    fun isBuiltIn(config: DesktopSourceConfig): Boolean = config.id == SEEDED_ID

    /**
     * Ensures the built-in Monochrome addon exists in [stored] with the current build's
     * endpoint URL while preserving the user's enabled toggle and learned download policy.
     */
    fun ensureBuiltIn(
        stored: List<DesktopSourceConfig>,
        defaultEnabled: Boolean = true,
        endpointUrl: String = url,
    ): List<DesktopSourceConfig> {
        val normalizedUrl = DesktopAddonClient.normalizeBase(endpointUrl)
        if (normalizedUrl.isBlank()) return stored
        val existing = stored.firstOrNull { it.id == SEEDED_ID }
        return if (existing != null) {
            stored.map { entry ->
                if (entry.id == SEEDED_ID) {
                    entry.copy(
                        kind = DesktopSourceKind.ADDON,
                        label = DEFAULT_LABEL,
                        baseUrl = normalizedUrl,
                    )
                } else {
                    entry
                }
            }
        } else {
            stored + DesktopSourceConfig(
                id = SEEDED_ID,
                kind = DesktopSourceKind.ADDON,
                label = DEFAULT_LABEL,
                baseUrl = normalizedUrl,
                enabled = defaultEnabled,
            )
        }
    }

    /** Strips the runtime URL before persisting so path-embedded keys never land on disk. */
    fun stripUrlForStorage(config: DesktopSourceConfig): DesktopSourceConfig =
        if (isBuiltIn(config)) config.copy(label = DEFAULT_LABEL, baseUrl = "") else config
}
