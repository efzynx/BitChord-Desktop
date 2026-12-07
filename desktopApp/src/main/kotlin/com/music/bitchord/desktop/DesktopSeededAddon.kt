package com.music.bitchord.desktop

import java.time.LocalDate

/**
 * Built-in Monochrome addon shipped natively with BitChord Desktop.
 *
 * Behaves like JioSaavn in Settings -> Sources: always present, toggleable on/off,
 * not editable and not removable. Supports comma-separated multi-keys with optional
 * `@YYYY-MM-DD` expiry dates (matching the server's `ADDON_KEYS` format) injected via
 * `-Dbitchord.addon.url` and `-Dbitchord.addon.keys`, automatically rotating to the
 * next valid key and surfacing a clear update notice if all keys expire.
 */
internal object DesktopSeededAddon {
    private const val URL_PROPERTY = "bitchord.addon.url"
    private const val KEYS_PROPERTY = "bitchord.addon.keys"
    const val DEFAULT_BASE_URL = "https://bitchorddesk-addon-efzyn-monochrome.today.ai.id"
    const val SEEDED_ID = "bitchord-desktop-addon"
    const val DEFAULT_LABEL = "BitChord Desktop (Monochrome)"

    internal data class KeyEntry(
        val key: String,
        val expiresAt: LocalDate? = null,
    )

    private val configuredBaseUrl: String = DesktopAddonClient.normalizeBase(
        System.getProperty(URL_PROPERTY)?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL,
    )
    private val configuredKeys: List<KeyEntry> = parseKeys(System.getProperty(KEYS_PROPERTY))

    @Volatile
    private var runtimeServerKeyRejected: Boolean = false

    /** Current normalized endpoint URL for today's active key. */
    val url: String
        get() = resolveEndpoint(configuredBaseUrl, configuredKeys, LocalDate.now())

    internal fun parseKeys(raw: String?): List<KeyEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { token ->
                val trimmed = token.trim()
                if (trimmed.isBlank()) return@mapNotNull null
                val keyPart = trimmed.substringBefore('@').trim().trim('/')
                if (keyPart.isBlank()) return@mapNotNull null
                val datePart = trimmed.substringAfter('@', "").trim().takeIf { it.isNotBlank() }
                val expiry = datePart?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                KeyEntry(key = keyPart, expiresAt = expiry)
            }
    }

    /**
     * Selects the active key for [today]: chooses the valid key with the earliest upcoming
     * expiry first (smooth rotation as older keys expire), falling back to non-expiring keys.
     */
    internal fun selectActiveKey(
        entries: List<KeyEntry>,
        today: LocalDate = LocalDate.now(),
    ): KeyEntry? {
        if (entries.isEmpty()) return null
        val valid = entries.filter { it.expiresAt == null || !today.isAfter(it.expiresAt) }
        if (valid.isEmpty()) return null
        val expiring = valid.filter { it.expiresAt != null }.minByOrNull { it.expiresAt!! }
        return expiring ?: valid.first()
    }

    internal fun isExpiredFor(
        entries: List<KeyEntry>,
        today: LocalDate = LocalDate.now(),
    ): Boolean = entries.isNotEmpty() && selectActiveKey(entries, today) == null

    internal fun resolveEndpoint(
        baseOrFullUrl: String?,
        entries: List<KeyEntry>,
        today: LocalDate = LocalDate.now(),
    ): String {
        val base = DesktopAddonClient.normalizeBase(
            baseOrFullUrl?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL,
        )
        if (entries.isEmpty()) return base
        val chosen = selectActiveKey(entries, today)?.key ?: entries.last().key
        return if (base.endsWith("/$chosen")) base else "$base/$chosen"
    }

    internal fun resolveUrl(propertyValue: String?): String =
        DesktopAddonClient.normalizeBase(
            propertyValue?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL,
        )

    fun isKeyExpired(today: LocalDate = LocalDate.now()): Boolean =
        isExpiredFor(configuredKeys, today) || runtimeServerKeyRejected

    fun markRuntimeKeyRejected(rejected: Boolean) {
        runtimeServerKeyRejected = rejected
    }

    fun expiredNotice(): String = DesktopStrings[
        "d_builtin_addon_key_expired",
        "Built-in addon key has expired. Please update BitChord Desktop.",
    ]

    fun isBuiltIn(config: DesktopSourceConfig): Boolean = config.id == SEEDED_ID

    /**
     * Ensures the built-in addon exists in [stored] with the current build's active endpoint URL
     * while preserving the user's enabled toggle and learned download policy.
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
