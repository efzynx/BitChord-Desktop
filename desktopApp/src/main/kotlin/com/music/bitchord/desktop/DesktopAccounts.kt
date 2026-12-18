package com.music.bitchord.desktop

import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.AccountChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/** One Personal or Brand identity available under a Google login. */
@Serializable
data class DesktopYouTubeProfile(
    val profileId: String,
    val name: String,
    val handle: String = "",
    val avatar: String? = null,
    val pageId: String? = null,
    val dataSyncId: String? = null,
    val authUser: String = "0",
    val isBrandAccount: Boolean = false,
)

/** A Google login kept independently from every other captured login. */
@Serializable
data class DesktopGoogleAccount(
    val accountId: String,
    val name: String = "",
    val email: String = "",
    val avatar: String? = null,
    val profiles: List<DesktopYouTubeProfile> = emptyList(),
    val activeProfileId: String? = null,
    /** The browser profile this session was taken from, as the path of its cookie store. */
    val sourceProfile: String? = null,
)

/** Every Google login this app is holding, and which channel it is acting as. */
internal object DesktopAccounts {

    private const val KEY_ACCOUNTS = "google_accounts_v1"
    private const val KEY_ACTIVE_ACCOUNT = "active_google_account_v1"
    private const val KEY_ACTIVE_PROFILE = "active_google_profile_v1"
    internal const val KEY_AUTO_RESYNC_YOUTUBE = "auto_resync_youtube"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val persistence get() = DesktopPersistence()
    private val resyncMutex = Mutex()

    private val _autoResyncEnabled = MutableStateFlow(persistence.boolean(KEY_AUTO_RESYNC_YOUTUBE, true))
    val autoResyncEnabled: StateFlow<Boolean> = _autoResyncEnabled.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _lastSyncAtMs = MutableStateFlow(0L)
    val lastSyncAtMs: StateFlow<Long> = _lastSyncAtMs.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    enum class ResyncOutcome {
        NO_ACCOUNT,
        SYNCED,
        RENEWED_FROM_BROWSER,
        SIGNED_OUT,
        NETWORK_ERROR,
    }

    fun setAutoResyncEnabled(enabled: Boolean) {
        if (_autoResyncEnabled.value == enabled) return
        _autoResyncEnabled.value = enabled
        persistence.saveBoolean(KEY_AUTO_RESYNC_YOUTUBE, enabled)
    }

    fun accounts(): List<DesktopGoogleAccount> {
        val raw = DesktopPreferenceChunks.read(persistence.preferences, KEY_ACCOUNTS) ?: return emptyList()
        return runCatching { json.decodeFromString<List<DesktopGoogleAccount>>(raw) }.getOrDefault(emptyList())
    }

    fun activeAccountId(): String? = persistence.string(KEY_ACTIVE_ACCOUNT).takeIf { it.isNotBlank() }

    fun activeProfileId(): String? = persistence.string(KEY_ACTIVE_PROFILE).takeIf { it.isNotBlank() }

    fun active(): DesktopGoogleAccount? =
        accounts().firstOrNull { it.accountId == activeAccountId() } ?: accounts().firstOrNull()

    fun activeProfile(): DesktopYouTubeProfile? {
        val account = active() ?: return null
        return account.profiles.firstOrNull { it.profileId == activeProfileId() }
            ?: account.profiles.firstOrNull { it.profileId == account.activeProfileId }
            ?: account.profiles.firstOrNull()
    }

    /** The identity for a stored account, or null when its cookie has gone. */
    fun sessionFor(account: DesktopGoogleAccount, profile: DesktopYouTubeProfile?): DesktopYouTubeAuth.Session? {
        val cookie = cookieOf(account.accountId) ?: return null
        return DesktopYouTubeAuth.Session(
            cookie = cookie,
            authUser = profile?.authUser ?: "0",
            pageId = profile?.pageId,
            dataSyncId = profile?.dataSyncId,
        )
    }

    /** Puts the chosen account into force, renewing it first if it has gone flat. */
    suspend fun activate(): DesktopYouTubeAuth.Session? {
        val account = active() ?: run {
            DesktopYouTubeAuth.adopt(null)
            return null
        }
        val profile = activeProfile()
        val stored = sessionFor(account, profile)
        if (stored == null) {
            DesktopTrackLog.log("account '${account.email.ifBlank { account.name }}' has no stored credential any more")
            DesktopYouTubeAuth.adopt(null)
            return null
        }
        return when (val probe = DesktopYouTubeSession.probeSessionScope(stored.cookie)) {
            is DesktopYouTubeSession.SessionScopeResult.Live -> {
                val session = healedIdentity(account, profile, stored, probe.session)
                DesktopYouTubeAuth.adopt(session)
                _lastSyncAtMs.value = System.currentTimeMillis()
                _lastSyncError.value = null
                session
            }
            is DesktopYouTubeSession.SessionScopeResult.NetworkError -> {
                // Keep the stored session while offline/reconnecting rather than signing out.
                DesktopTrackLog.log("youtube: retaining stored session while offline (${probe.reason})")
                DesktopYouTubeAuth.adopt(stored)
                stored
            }
            DesktopYouTubeSession.SessionScopeResult.SignedOut -> {
                DesktopTrackLog.log("the stored session has expired; looking for a fresh one in the browser it came from")
                val renewed = renewFromBrowser(account, profile)
                if (renewed == null) {
                    DesktopTrackLog.log("could not renew the session; browsing as a guest until it is signed in again")
                    DesktopYouTubeAuth.adopt(null)
                } else {
                    _lastSyncAtMs.value = System.currentTimeMillis()
                    _lastSyncError.value = null
                }
                renewed
            }
        }
    }

    /**
     * Re-validates the active YouTube session, renews cookies from the source browser if expired,
     * and refreshes account profile metadata and channel switchers.
     */
    suspend fun resync(forceBrowserRenewal: Boolean = false): ResyncOutcome = resyncMutex.withLock {
        val account = active() ?: return@withLock ResyncOutcome.NO_ACCOUNT
        val profile = activeProfile()
        val stored = sessionFor(account, profile)
        _syncing.value = true
        _lastSyncError.value = null
        try {
            var outcome = ResyncOutcome.SYNCED
            val activeSession: DesktopYouTubeAuth.Session? = if (stored != null && !forceBrowserRenewal) {
                when (val probe = DesktopYouTubeSession.probeSessionScope(stored.cookie)) {
                    is DesktopYouTubeSession.SessionScopeResult.Live -> {
                        healedIdentity(account, profile, stored, probe.session)
                    }
                    is DesktopYouTubeSession.SessionScopeResult.NetworkError -> {
                        _lastSyncError.value = probe.reason
                        return@withLock ResyncOutcome.NETWORK_ERROR
                    }
                    DesktopYouTubeSession.SessionScopeResult.SignedOut -> {
                        outcome = ResyncOutcome.RENEWED_FROM_BROWSER
                        renewFromBrowser(account, profile)
                    }
                }
            } else {
                outcome = ResyncOutcome.RENEWED_FROM_BROWSER
                renewFromBrowser(account, profile)
            }

            if (activeSession == null) {
                DesktopYouTubeAuth.adopt(null)
                _lastSyncError.value = DesktopStrings["d_session_expired_sign_in_again", "Session expired. Sign in again to sync."]
                return@withLock ResyncOutcome.SIGNED_OUT
            }

            DesktopYouTubeAuth.adopt(activeSession)
            refreshAccountMetadata(account, activeSession)
            _lastSyncAtMs.value = System.currentTimeMillis()
            _lastSyncError.value = null
            DesktopTrackLog.log("youtube: account re-sync completed (${outcome.name.lowercase()})")
            outcome
        } finally {
            _syncing.value = false
        }
    }

    private suspend fun refreshAccountMetadata(
        account: DesktopGoogleAccount,
        session: DesktopYouTubeAuth.Session,
    ) {
        val details = DesktopSearchClient.accountMenu().getOrNull()?.let(DesktopAccountParser::account)
        val channels = DesktopSearchClient.accountsList().getOrNull()?.let(DesktopAccountParser::channels).orEmpty()
        if (details == null && channels.isEmpty()) return
        val currentAccount = accounts().firstOrNull { it.accountId == account.accountId } ?: account
        val updatedProfiles = if (channels.isNotEmpty()) {
            channels.map { channel ->
                DesktopYouTubeProfile(
                    profileId = channel.pageId ?: channel.dataSyncId ?: "profile:" + digest(channel.name).take(16),
                    name = channel.name,
                    handle = channel.subtitle,
                    avatar = channel.thumbnailUrl,
                    pageId = channel.pageId,
                    dataSyncId = channel.dataSyncId,
                    authUser = session.authUser,
                    isBrandAccount = channel.pageId != null,
                )
            }
        } else {
            currentAccount.profiles
        }
        val preferredProfileId = activeProfileId() ?: currentAccount.activeProfileId
        val matchedProfile = updatedProfiles.firstOrNull { it.profileId == preferredProfileId }
            ?: updatedProfiles.firstOrNull { it.pageId != null && it.pageId == session.pageId }
            ?: updatedProfiles.firstOrNull { it.dataSyncId != null && it.dataSyncId == session.dataSyncId }
            ?: updatedProfiles.firstOrNull()
        val updated = currentAccount.copy(
            name = details?.name?.takeIf(String::isNotBlank) ?: currentAccount.name,
            email = details?.email?.takeIf(String::isNotBlank) ?: currentAccount.email,
            avatar = details?.thumbnailUrl?.takeIf(String::isNotBlank) ?: currentAccount.avatar,
            profiles = updatedProfiles,
            activeProfileId = matchedProfile?.profileId ?: currentAccount.activeProfileId,
        )
        if (updated != currentAccount) {
            write(accounts().map { if (it.accountId == updated.accountId) updated else it })
        }
        if (matchedProfile != null && matchedProfile.profileId != activeProfileId()) {
            persistence.saveString(KEY_ACTIVE_PROFILE, matchedProfile.profileId)
        }
    }

    /**
     * The live shell's own answer about who this cookie acts as, unless the
     * listener deliberately picked a brand channel.
     *
     * What activate() used to do was adopt [stored] — the identity captured
     * when the login was saved — even though it had just gone and read [live],
     * the same question answered by the shell *now*. Google rotates an
     * account's `dataSyncId`, so a stored personal identity can silently go
     * stale; sending it as `onBehalfOfUser` is answered 400 INVALID_ARGUMENT
     * on every browse and next from then on, and this app's own log caught the
     * mismatch and still kept the stale side ("server shell identity differs
     * from selected profile; retaining override"). The feed 400s, radio and
     * history die, and only luck (a run that installed no override) says the
     * account is fine.
     *
     * For the account's own channel there is nothing to preserve: the shell's
     * fresh pair *is* the identity, so it is adopted, written back over the
     * stored profile, and used. A brand channel is different — there the
     * stored pair is the whole point of the override (the shell offers the
     * account's default, not the channel the listener chose), so it stands.
     * Android's equivalent guard is `loadChannels`, which re-detects profiles
     * and refreshes ids on every account load.
     */
    private fun healedIdentity(
        account: DesktopGoogleAccount,
        profile: DesktopYouTubeProfile?,
        stored: DesktopYouTubeAuth.Session,
        live: DesktopYouTubeAuth.Session,
    ): DesktopYouTubeAuth.Session {
        // No stored profile at all, or the listener did not pick a brand one:
        // the shell's answer wins, and the stored record learns from it.
        val brand = profile?.pageId?.takeIf { it.isNotBlank() }
        if (brand == null) {
            val changed = stored.dataSyncId != live.dataSyncId ||
                stored.authUser != live.authUser
            if (changed) {
                val fresh = profile?.copy(
                    dataSyncId = live.dataSyncId,
                    authUser = live.authUser,
                ) ?: DesktopYouTubeProfile(
                    profileId = live.dataSyncId ?: account.accountId,
                    name = account.name.ifBlank { "YouTube Music" },
                    handle = account.email,
                    avatar = account.avatar,
                    pageId = null,
                    dataSyncId = live.dataSyncId,
                    authUser = live.authUser,
                    isBrandAccount = false,
                )
                write(
                    accounts().map {
                        if (it.accountId == account.accountId) {
                            it.copy(
                                profiles = it.profiles.map { existing ->
                                    if (existing.profileId == fresh.profileId) fresh else existing
                                },
                                activeProfileId = fresh.profileId,
                            )
                        } else {
                            it
                        }
                    },
                )
                DesktopTrackLog.log(
                    "adopted the shell's fresh channel identity" +
                        if (stored.dataSyncId != live.dataSyncId) " (the stored one had gone stale)" else "",
                )
            }
            return live
        }
        // Brand channel: keep what the listener picked, but take the live
        // session's fresh cookie context for everything else.
        return stored
    }

    /** Reads the source browser's cookies again and saves them if they are live. */
    private suspend fun renewFromBrowser(
        account: DesktopGoogleAccount,
        profileHint: DesktopYouTubeProfile? = null,
    ): DesktopYouTubeAuth.Session? {
        val candidates = DesktopBrowserCookies.profiles()
        // The one it came from first, then any other holding a live session for the *same account*
        // — matched on the id the shell reports, not on the path.
        val ordered = candidates.sortedByDescending { it.database.toString() == account.sourceProfile }
        for (profile in ordered) {
            val jar = (DesktopBrowserCookies.read(profile) as? DesktopBrowserCookies.Result.Session)?.cookie
                ?: continue
            val scope = DesktopYouTubeSession.adoptSessionScope(jar) ?: continue
            val belongs = scope.dataSyncId == account.accountId ||
                (account.sourceProfile != null && profile.database.toString() == account.sourceProfile)
            if (!belongs) continue
            val targetBrandPageId = profileHint?.pageId?.takeIf { it.isNotBlank() }
            val resolvedSession = if (targetBrandPageId != null) {
                DesktopYouTubeAuth.Session(
                    cookie = jar,
                    authUser = scope.authUser,
                    pageId = targetBrandPageId,
                    dataSyncId = profileHint.dataSyncId ?: scope.dataSyncId,
                )
            } else {
                scope
            }
            DesktopYouTubeAuth.adopt(resolvedSession)
            writeCookie(account.accountId, jar)
            rememberSource(account, profile.database.toString())
            DesktopTrackLog.log("renewed the session from ${profile.label}")
            return resolvedSession
        }
        return null
    }

    /** Notes where a renewal came from, so the next one starts there. */
    private fun rememberSource(account: DesktopGoogleAccount, source: String) {
        if (account.sourceProfile == source) return
        write(accounts().map { if (it.accountId == account.accountId) it.copy(sourceProfile = source) else it })
    }

    /** Puts the chosen account and channel into force for this process. */
    fun applyActive(): DesktopYouTubeAuth.Session? {
        val account = active()
        if (account == null) {
            DesktopYouTubeAuth.adopt(null)
            return null
        }
        val session = sessionFor(account, activeProfile())
        DesktopYouTubeAuth.adopt(session)
        if (session == null) {
            DesktopTrackLog.log("account '${account.email.ifBlank { account.name }}' has no stored credential any more")
        }
        return session
    }

    /** Saves a captured login and makes it the active one. */
    fun save(
        cookie: String,
        scope: DesktopYouTubeAuth.Session,
        details: Account?,
        channels: List<AccountChannel>,
        sourceProfile: String? = null,
    ): DesktopGoogleAccount {
        val accountId = scope.dataSyncId?.takeIf { it.isNotBlank() } ?: digest(cookie).take(24)
        val profiles = channels.map { channel ->
            DesktopYouTubeProfile(
                profileId = channel.pageId ?: channel.dataSyncId ?: "profile:" + digest(channel.name).take(16),
                name = channel.name,
                handle = channel.subtitle,
                avatar = channel.thumbnailUrl,
                pageId = channel.pageId,
                dataSyncId = channel.dataSyncId,
                authUser = scope.authUser,
                isBrandAccount = channel.pageId != null,
            )
        }.ifEmpty {
            // No switcher answer is not the same as no channels: every login has at least the one
            // the shell is already acting as.
            listOf(
                DesktopYouTubeProfile(
                    profileId = scope.pageId ?: scope.dataSyncId ?: accountId,
                    name = details?.name?.ifBlank { null } ?: "YouTube Music",
                    handle = details?.email.orEmpty(),
                    avatar = details?.thumbnailUrl,
                    pageId = scope.pageId,
                    dataSyncId = scope.dataSyncId,
                    authUser = scope.authUser,
                    isBrandAccount = scope.pageId != null,
                ),
            )
        }
        val chosen = profiles.firstOrNull { it.pageId != null && it.pageId == scope.pageId }
            ?: profiles.firstOrNull { it.dataSyncId != null && it.dataSyncId == scope.dataSyncId }
            ?: profiles.first()
        val account = DesktopGoogleAccount(
            accountId = accountId,
            name = details?.name.orEmpty(),
            email = details?.email.orEmpty(),
            avatar = details?.thumbnailUrl,
            profiles = profiles,
            activeProfileId = chosen.profileId,
            sourceProfile = sourceProfile ?: accounts().firstOrNull { it.accountId == accountId }?.sourceProfile,
        )
        writeCookie(accountId, cookie)
        write(accounts().filterNot { it.accountId == accountId } + account)
        select(accountId, chosen.profileId)
        return account
    }

    fun select(accountId: String, profileId: String?) {
        persistence.saveString(KEY_ACTIVE_ACCOUNT, accountId)
        persistence.saveString(KEY_ACTIVE_PROFILE, profileId.orEmpty())
        applyActive()
    }

    fun remove(accountId: String) {
        DesktopSecretStore.remove(attributesFor(accountId))
        persistence.saveString(cookieFallbackKey(accountId), "")
        val remaining = accounts().filterNot { it.accountId == accountId }
        write(remaining)
        val next = remaining.firstOrNull()
        persistence.saveString(KEY_ACTIVE_ACCOUNT, next?.accountId.orEmpty())
        persistence.saveString(KEY_ACTIVE_PROFILE, next?.activeProfileId.orEmpty())
        applyActive()
    }

    private fun write(value: List<DesktopGoogleAccount>) {
        DesktopPreferenceChunks.write(persistence.preferences, KEY_ACCOUNTS, json.encodeToString(kotlinx.serialization.builtins.ListSerializer(DesktopGoogleAccount.serializer()), value))
    }

    // ---- Where the credential itself lives ---------------------------------

    private fun attributesFor(accountId: String) =
        mapOf("application" to "bitchord", "account" to accountId)

    /** The keyring first, and a preference only when there is no keyring. */
    private fun writeCookie(accountId: String, cookie: String) {
        val stored = DesktopSecretStore.store(
            label = DesktopStrings["d_bitchord_youtube_music_session", "BitChord — YouTube Music session"],
            attributes = attributesFor(accountId),
            secret = cookie.toByteArray(Charsets.UTF_8),
        )
        if (stored) {
            persistence.saveString(cookieFallbackKey(accountId), "")
        } else {
            DesktopTrackLog.log("no keyring available; keeping the session in preferences instead")
            DesktopPreferenceChunks.write(persistence.preferences, cookieFallbackKey(accountId), cookie)
        }
    }

    fun cookieOf(accountId: String): String? =
        DesktopSecretStore.lookup(attributesFor(accountId))?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
            ?: DesktopPreferenceChunks.read(persistence.preferences, cookieFallbackKey(accountId))
                ?.takeIf { it.isNotBlank() }

    private fun cookieFallbackKey(accountId: String) = "google_cookie_$accountId"

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/** Reads the account renderers out of YouTube Music's own account endpoints. */
internal object DesktopAccountParser {

    /** Name, email and photo, from the header the account menu opens with. */
    fun account(root: JsonElement): Account? {
        val header = DesktopSearchClient.renderers(root, "activeAccountHeaderRenderer").firstOrNull() ?: return null
        val name = header.text("accountName")
        if (name.isBlank()) return null
        return Account(
            name = name,
            email = header.text("email").ifBlank { header.text("channelHandle") },
            thumbnailUrl = header.photo(),
        )
    }

    /** The channels a switcher response offers, in the order YouTube lists them. */
    fun channels(root: JsonElement): List<AccountChannel> =
        DesktopSearchClient.renderers(root, "accountItem").mapNotNull { item ->
            val name = item.text("accountName")
            if (name.isBlank()) return@mapNotNull null
            val pageId = item.findString("pageId")
            // `<accountSyncId>||<sessionSyncId>`; only the first half names the account, exactly as
            // in the shell's own DATASYNC_ID.
            val dataSyncId = item.findString("datasyncIdToken")?.substringBefore("||")?.takeIf { it.isNotBlank() }
            if (pageId == null && dataSyncId == null) return@mapNotNull null
            AccountChannel(
                name = name,
                subtitle = item.text("channelHandle").ifBlank { item.text("accountByline") },
                thumbnailUrl = item.photo(),
                pageId = pageId,
                dataSyncId = dataSyncId,
                activeOnWeb = (item["isSelected"] as? JsonPrimitive)?.content == "true",
            )
        }.distinctBy { it.key }

    /** A renderer's `runs`/`simpleText` field, whichever it used. */
    private fun JsonObject.text(field: String): String {
        val node = this[field] as? JsonObject ?: return ""
        (node["runs"] as? JsonArray)?.let { runs ->
            return runs.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
        }
        return node["simpleText"]?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    /** The largest thumbnail the account photo offers. */
    private fun JsonObject.photo(): String? =
        ((this["accountPhoto"] as? JsonObject)?.get("thumbnails") as? JsonArray)
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull

    /** The first value of [key] anywhere inside, whatever it is wrapped in. */
    private fun JsonElement.findString(key: String): String? = when (this) {
        is JsonObject -> (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: values.firstNotNullOfOrNull { it.findString(key) }
        is JsonArray -> firstNotNullOfOrNull { it.findString(key) }
        else -> null
    }
}
