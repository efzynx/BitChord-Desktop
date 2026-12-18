package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.sharedui.resources.Res as SharedRes
import com.music.bitchord.sharedui.resources.ic_discord
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Everything the account integrations can be told, on one panel.
 *
 * Android splits this across an Account screen and a Discord screen; a desktop
 * Settings sheet has no navigation stack to push onto, so it goes behind one
 * row the way the lyrics sources do. The content, the order and the wording are
 * Android's.
 */
internal class DesktopDiscordConnection(
    val canSignIn: Boolean,
    val signingIn: Boolean,
    val error: String?,
    val onSignIn: () -> Unit,
    val onEnterToken: () -> Unit,
)

@Composable
internal fun DesktopIntegrationsDialog(
    spotify: DesktopSpotifyConnection,
    youtubeAccountLabel: String? = null,
    youtubeSignedIn: Boolean = false,
    onResyncYouTube: (() -> Unit)? = null,
    onOpenYouTubeAccounts: (() -> Unit)? = null,
    onOpenDiscord: () -> Unit,
    onOpenLastfm: () -> Unit,
    onOpenListenBrainz: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isPage = LocalDesktopPanelIsPage.current

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 460) {
        if (isPage) {
            Column(Modifier.fillMaxSize()) {
                DesktopSettingsSubPageHeader(
                    title = DesktopStrings["account_integrations", "Account & integrations"],
                    onBack = onDismiss,
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 32.dp),
                ) {
                    YouTubeAccountSection(
                        accountLabel = youtubeAccountLabel,
                        signedIn = youtubeSignedIn,
                        onResync = onResyncYouTube,
                        onOpenAccounts = onOpenYouTubeAccounts,
                    )
                    SpotifySection(spotify)
                    DiscordSummarySection(onOpenDiscord)
                    ScrobblingSection(onOpenLastfm, onOpenListenBrainz)
                }
            }
        } else {
            Column(
                desktopPanelBody(cardMax = 620.dp).verticalScroll(rememberScrollState()),
            ) {
                Text(
                    DesktopStrings["account_integrations", "Account & integrations"],
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopInk,
                    modifier = Modifier.padding(start = panelInset(20.dp), end = panelInset(20.dp), top = 18.dp, bottom = 12.dp),
                )
                YouTubeAccountSection(
                    accountLabel = youtubeAccountLabel,
                    signedIn = youtubeSignedIn,
                    onResync = onResyncYouTube,
                    onOpenAccounts = onOpenYouTubeAccounts,
                )
                SpotifySection(spotify)
                DiscordSummarySection(onOpenDiscord)
                ScrobblingSection(onOpenLastfm, onOpenListenBrainz)
            }
            DesktopCardRule()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = panelInset(16.dp), vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(DesktopStrings["done", "Done"], color = DesktopAccent) }
            }
        }
    }
}

@Composable
private fun YouTubeAccountSection(
    accountLabel: String?,
    signedIn: Boolean,
    onResync: (() -> Unit)?,
    onOpenAccounts: (() -> Unit)?,
) {
    val autoResync by DesktopAccounts.autoResyncEnabled.collectAsState()
    val syncing by DesktopAccounts.syncing.collectAsState()
    val lastSyncAtMs by DesktopAccounts.lastSyncAtMs.collectAsState()
    val lastError by DesktopAccounts.lastSyncError.collectAsState()
    val page = LocalDesktopPanelIsPage.current

    val statusText = when {
        syncing -> DesktopStrings["d_youtube_resyncing", "Syncing YouTube account…"]
        !lastError.isNullOrBlank() -> lastError
        signedIn && lastSyncAtMs > 0L -> {
            val formatted = java.time.Instant.ofEpochMilli(lastSyncAtMs)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalTime()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            DesktopStrings.format(
                "d_youtube_last_synced",
                formatted,
                fallback = "Last synced at %1\$s",
            )
        }
        signedIn -> DesktopStrings["signed_in", "Signed in"]
        else -> DesktopStrings["d_not_signed_in", "Not signed in"]
    }

    PanelGroup(
        header = DesktopStrings["d_youtube_music_account", "YouTube Music account"],
        footer = DesktopStrings[
            "d_youtube_resync_footer",
            "Keeps your YouTube Music session, library playlists, and liked tracks up to date automatically.",
        ],
    ) {
        if (onOpenAccounts != null) {
            val accountInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
                    .desktopGlassPress(RectangleShape, interactionSource = accountInteraction, pressScale = 0.992f, hoverScale = 1f)
                    .clickable(interactionSource = accountInteraction, indication = null, onClick = onOpenAccounts)
                    .heightIn(min = if (page) 56.dp else 48.dp)
                    .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = if (page) 12.dp else 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PanelRowLeadingIcon(icon = Icons.Rounded.Person, iconPainter = null, enabled = true)
                Column(Modifier.weight(1f)) {
                    Text(
                        accountLabel?.takeIf(String::isNotBlank)
                            ?: DesktopStrings["accounts", "Accounts"],
                        color = DesktopInk,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!statusText.isNullOrBlank()) {
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!lastError.isNullOrBlank()) DesktopDestructive else DesktopSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (syncing) {
                    CircularProgressIndicator(
                        color = DesktopAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            DesktopCardRule(alwaysVisible = true)
        }
        PanelSwitchRow(
            title = DesktopStrings["d_auto_resync_youtube", "Auto re-sync YouTube account"],
            subtitle = DesktopStrings[
                "d_auto_resync_youtube_subtitle",
                "Automatically refresh your session, playlists, and liked songs when reconnecting or periodically",
            ],
            checked = autoResync,
            icon = Icons.Rounded.Sync,
            onCheckedChange = DesktopAccounts::setAutoResyncEnabled,
        )
        if (onResync != null && (signedIn || !accountLabel.isNullOrBlank())) {
            DesktopCardRule(alwaysVisible = true)
            val syncInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
                    .desktopGlassPress(RectangleShape, interactionSource = syncInteraction, enabled = !syncing, pressScale = 0.992f, hoverScale = 1f)
                    .clickable(interactionSource = syncInteraction, indication = null, enabled = !syncing, onClick = onResync)
                    .heightIn(min = if (page) 52.dp else 44.dp)
                    .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = if (page) 12.dp else 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PanelRowLeadingIcon(icon = Icons.Rounded.Refresh, iconPainter = null, enabled = !syncing)
                Column(Modifier.weight(1f)) {
                    Text(
                        DesktopStrings["d_resync_youtube_now", "Re-sync now"],
                        color = if (!syncing) DesktopInk else DesktopSecondary,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        DesktopStrings[
                            "d_resync_youtube_now_subtitle",
                            "Refresh session cookies, channel profile, library playlists, and liked tracks",
                        ],
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                }
            }
        }
    }
}

/** Dedicated Discord settings page reached via Account & integrations -> Discord. */
@Composable
internal fun DesktopDiscordPage(
    song: Song?,
    positionMs: Long = 0L,
    durationMs: Long = 0L,
    playerPosition: PlaybackPosition? = null,
    isPlaying: Boolean = false,
    playbackSpeed: Float = 1f,
    discord: DesktopDiscordConnection,
    onDismiss: () -> Unit,
) {
    var choosing by remember { mutableStateOf<DiscordChoice?>(null) }
    var editing by remember { mutableStateOf<DiscordField?>(null) }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 460) {
        Column(Modifier.fillMaxSize()) {
            DesktopSettingsSubPageHeader(
                title = DesktopStrings["discord", "Discord"],
                onBack = onDismiss,
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
            ) {
                DiscordSection(
                    song = song,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    playerPosition = playerPosition,
                    isPlaying = isPlaying,
                    playbackSpeed = playbackSpeed,
                    discord = discord,
                    onChoose = { choosing = it },
                    onEdit = { editing = it },
                )
            }
        }
    }

    choosing?.let { choice ->
        DesktopChoiceDialog(
            title = choice.title,
            message = choice.message,
            options = choice.options,
            selected = choice.selected(),
            onSelect = { choice.onSelect(it); choosing = null },
            onDismiss = { choosing = null },
        )
    }
    editing?.let { field ->
        DesktopTextValueDialog(
            title = field.title,
            message = field.message,
            initial = field.initial(),
            placeholder = field.placeholder,
            onSave = { field.onSave(it); editing = null },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun DiscordSummarySection(onOpenDiscord: () -> Unit) {
    val local by DesktopDiscordRpc.localClient.collectAsState()
    val token by DesktopDiscordRpc.token.collectAsState()
    val username by DesktopDiscordRpc.username.collectAsState()
    val displayName by DesktopDiscordRpc.displayName.collectAsState()
    val avatarUrl by DesktopDiscordRpc.avatarUrl.collectAsState()
    val rpcEnabled by DesktopDiscordRpc.enabled.collectAsState()
    LaunchedEffect(Unit) {
        DesktopDiscordRpc.refreshLocalClient()
        DesktopDiscordRpc.refreshAccountInfo()
    }

    val connected = local || token.isNotBlank()
    val page = LocalDesktopPanelIsPage.current
    val interaction = remember { MutableInteractionSource() }

    PanelGroup(
        header = DesktopStrings["discord", "Discord"],
        footer = DesktopStrings[
            "discord_presence_footer",
            "The card updates when the track, position or playback state changes. It clears when playback stops.",
        ],
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
                .desktopGlassPress(RectangleShape, interactionSource = interaction, pressScale = 0.992f, hoverScale = 1f)
                .clickable(interactionSource = interaction, indication = null, onClick = onOpenDiscord)
                .heightIn(min = if (page) 56.dp else 48.dp)
                .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = if (page) 12.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (token.isNotBlank() && avatarUrl.isNotBlank()) {
                DesktopArtwork(
                    url = avatarUrl,
                    modifier = Modifier.size(28.dp).clip(CircleShape),
                    px = 64,
                )
            } else {
                Icon(
                    painter = painterResource(SharedRes.drawable.ic_discord),
                    contentDescription = null,
                    tint = Color(0xFF5865F2),
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = DesktopStrings["discord", "Discord"],
                    style = MaterialTheme.typography.bodyLarge,
                    color = DesktopInk,
                )
                Text(
                    text = when {
                        local && token.isNotBlank() -> DesktopStrings.format(
                            "d_discord_connected_local_and_account",
                            username.ifBlank { displayName },
                            fallback = "Local client active · @%1\$s",
                        )
                        local -> DesktopStrings["d_discord_desktop_app", "Discord Desktop App"]
                        token.isNotBlank() -> {
                            val handle = username.ifBlank { displayName }
                            if (username.isNotBlank()) "@$username" else handle
                        }
                        else -> DesktopStrings["rich_presence", "Rich presence"]
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (connected) {
                Text(
                    text = if (rpcEnabled) {
                        DesktopStrings["connected", "Connected"]
                    } else {
                        DesktopStrings["d_off", "Off"]
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopSecondary,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = null,
                tint = DesktopSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** The Spotify account, as the app holds it: an `sp_dc` cookie, and how to get or drop one. */
internal class DesktopSpotifyConnection(
    val connected: Boolean,
    /** Whether the sign-in window can be shown; without it only pasting is left. */
    val canSignIn: Boolean,
    val signingIn: Boolean,
    val error: String?,
    /** Opens the sign-in window, or closes the one already open. */
    val onSignIn: () -> Unit,
    val onPasteCookie: () -> Unit,
    val onDisconnect: () -> Unit,
)

/** Android's Spotify group, with Canvas in place of the playlists the desktop does not show yet. */
@Composable
private fun SpotifySection(spotify: DesktopSpotifyConnection) {
    PanelGroup(
        header = "Spotify",
        footer = spotify.error
            ?: "Sign in to show Spotify Canvas behind your tracks. Playback uses YouTube Music.",
    ) {
        PanelActionRow(
            title = "Spotify",
            subtitle = when {
                spotify.connected -> DesktopStrings["connected", "Connected"]
                spotify.signingIn -> "Finish signing in in the Spotify window. Click to cancel"
                spotify.canSignIn -> "Click to sign in"
                else -> "Click to paste your sp_dc cookie"
            },
            destructive = false,
            onClick = {
                when {
                    // Connected: the cookie page, to see or replace what is held.
                    spotify.connected || !spotify.canSignIn -> spotify.onPasteCookie()
                    else -> spotify.onSignIn()
                }
            },
        )
        if (spotify.connected) {
            DesktopCardRule(alwaysVisible = true)
            PanelActionRow(
                title = DesktopStrings["spotify_disconnect", "Disconnect"],
                subtitle = "Forgets the sp_dc cookie; Canvas stops until you sign in again",
                destructive = true,
                onClick = spotify.onDisconnect,
            )
        } else if (spotify.canSignIn && !spotify.signingIn) {
            DesktopCardRule(alwaysVisible = true)
            PanelActionRow(
                title = "Paste a cookie instead",
                subtitle = "Copy sp_dc from open.spotify.com yourself",
                destructive = false,
                onClick = spotify.onPasteCookie,
            )
        }
    }
}

@Composable
private fun DiscordAccountCard(
    local: Boolean,
    token: String,
    displayName: String,
    username: String,
    avatarUrl: String,
    status: String,
    discord: DesktopDiscordConnection,
) {
    val page = LocalDesktopPanelIsPage.current
    val hasAccount = token.isNotBlank()
    val connected = local || hasAccount
    val statusColor = when (status) {
        "idle" -> Color(0xFFF0B232)
        "dnd" -> Color(0xFFF23F43)
        else -> Color(0xFF23A55A)
    }
    val interaction = remember { MutableInteractionSource() }
    val cardClickable = !connected && discord.canSignIn

    PanelGroup(
        header = DesktopStrings["discord", "Discord"],
        footer = discord.error ?: if (!connected) {
            DesktopStrings[
                "discord_sign_in_footer",
                "Signing in opens Discord's login page. Nothing is typed into BitChord.",
            ]
        } else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (cardClickable) {
                        Modifier
                            .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
                            .desktopGlassPress(RectangleShape, interactionSource = interaction, pressScale = 0.992f, hoverScale = 1f)
                            .clickable(interactionSource = interaction, indication = null, onClick = discord.onSignIn)
                    } else Modifier,
                )
                .heightIn(min = if (page) 60.dp else 54.dp)
                .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp)) {
                if (hasAccount && avatarUrl.isNotBlank()) {
                    DesktopArtwork(
                        url = avatarUrl,
                        modifier = Modifier.size(44.dp).clip(CircleShape),
                        px = 96,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF5865F2).copy(alpha = if (connected) 0.22f else 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(SharedRes.drawable.ic_discord),
                            contentDescription = null,
                            tint = Color(0xFF5865F2),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (connected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(DesktopCardFill)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(if (local && !hasAccount) Color(0xFF23A55A) else statusColor),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = when {
                        hasAccount -> displayName.ifBlank { username.ifBlank { DesktopStrings["discord_account", "Discord account"] } }
                        local -> DesktopStrings["d_discord_desktop_app", "Discord Desktop App"]
                        discord.signingIn -> DesktopStrings["d_discord_signing_in", "Signing in to Discord…"]
                        discord.canSignIn -> DesktopStrings["sign_in_discord", "Sign in to Discord"]
                        else -> DesktopStrings["discord_account", "Discord account"]
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = DesktopInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        hasAccount && local -> DesktopStrings.format(
                            "d_discord_connected_local_and_account",
                            username.ifBlank { displayName },
                            fallback = "Local client active · @%1\$s",
                        )
                        hasAccount && username.isNotBlank() -> "@$username"
                        local -> DesktopStrings[
                            "d_discord_local_subtitle",
                            "Sharing through the Discord app on this computer",
                        ]
                        discord.signingIn -> DesktopStrings[
                            "d_discord_signing_in_subtitle",
                            "Finish signing in in the Discord window. Click to cancel",
                        ]
                        discord.canSignIn -> DesktopStrings[
                            "d_discord_sign_in_subtitle",
                            "Click to sign in via Discord or launch the Discord desktop app",
                        ]
                        else -> DesktopStrings[
                            "enter_token_instead_subtitle",
                            "Use this if the login page does not load",
                        ]
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!connected && discord.canSignIn) {
                Spacer(Modifier.width(8.dp))
                DesktopGlassPillButton(
                    text = if (discord.signingIn) {
                        DesktopStrings["cancel", "Cancel"]
                    } else {
                        DesktopStrings["d_connect", "Connect"]
                    },
                    accent = !discord.signingIn,
                    onClick = discord.onSignIn,
                )
            } else if (hasAccount) {
                Spacer(Modifier.width(8.dp))
                DesktopGlassPillButton(
                    text = DesktopStrings["disconnect", "Disconnect"],
                    destructive = true,
                    onClick = DesktopDiscordRpc::signOut,
                )
            }
        }
        if (!local && !hasAccount) {
            DesktopCardRule(alwaysVisible = true)
            PanelActionRow(
                title = DesktopStrings["enter_token_instead", "Enter a token instead"],
                subtitle = DesktopStrings["enter_token_instead_subtitle", "Use this if the login page does not load"],
                destructive = false,
                onClick = discord.onEnterToken,
            )
        }
    }
}

@Composable
private fun DiscordNoticeCard(
    text: String,
    onDismiss: () -> Unit,
) {
    PanelGroup {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopSecondary,
            )
            Text(
                text = DesktopStrings["got_it", "Got it"],
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = DesktopAccent,
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun DiscordSection(
    song: Song?,
    positionMs: Long,
    durationMs: Long,
    playerPosition: PlaybackPosition?,
    isPlaying: Boolean,
    playbackSpeed: Float,
    discord: DesktopDiscordConnection,
    onChoose: (DiscordChoice) -> Unit,
    onEdit: (DiscordField) -> Unit,
) {
    val local by DesktopDiscordRpc.localClient.collectAsState()
    val token by DesktopDiscordRpc.token.collectAsState()
    val username by DesktopDiscordRpc.username.collectAsState()
    val displayName by DesktopDiscordRpc.displayName.collectAsState()
    val avatarUrl by DesktopDiscordRpc.avatarUrl.collectAsState()
    val rpcEnabled by DesktopDiscordRpc.enabled.collectAsState()
    val useDetails by DesktopDiscordSettings.useDetails.collectAsState()
    val advanced by DesktopDiscordSettings.advancedMode.collectAsState()
    val status by DesktopDiscordSettings.status.collectAsState()
    val activityType by DesktopDiscordSettings.activityType.collectAsState()
    val activityName by DesktopDiscordSettings.activityName.collectAsState()
    val button1Text by DesktopDiscordSettings.button1Text.collectAsState()
    val button1Visible by DesktopDiscordSettings.button1Visible.collectAsState()
    val button2Text by DesktopDiscordSettings.button2Text.collectAsState()
    val button2Visible by DesktopDiscordSettings.button2Visible.collectAsState()
    val showAudioQuality by DesktopDiscordSettings.showAudioQuality.collectAsState()
    val infoDismissed by DesktopDiscordSettings.infoDismissed.collectAsState()
    val nerdStats by NerdStats.current.collectAsState()
    val bitPerfectStatus by DesktopBitPerfect.status.collectAsState()
    LaunchedEffect(Unit) {
        DesktopDiscordRpc.refreshLocalClient()
        DesktopDiscordRpc.refreshAccountInfo()
    }

    val connected = local || token.isNotBlank()

    DiscordAccountCard(
        local = local,
        token = token,
        displayName = displayName,
        username = username,
        avatarUrl = avatarUrl,
        status = status,
        discord = discord,
    )

    AnimatedVisibility(visible = !local && !infoDismissed) {
        DiscordNoticeCard(
            text = DesktopStrings[
                "discord_token_warning",
                "Discord does not offer an API that lets apps set your presence, so this feature signs in as your account and uses Discord's protocol. Your token stays on this device and is sent only to Discord. It grants access to your full account, and account automation violates Discord's terms. Use it only if you accept that risk.",
            ],
            onDismiss = { DesktopDiscordSettings.setInfoDismissed(true) },
        )
    }

    PanelGroup(
        header = DesktopStrings["rich_presence", "Rich presence"],
        footer = DesktopStrings[
            "discord_presence_footer",
            "The card updates when the track, position or playback state changes. It clears when playback stops.",
        ],
    ) {
        PanelSwitchRow(
            title = DesktopStrings["show_what_playing", "Show what I am playing"],
            subtitle = when {
                !connected -> DesktopStrings["connect_account_first", "Connect an account first"]
                local -> DesktopStrings["d_discord_local_subtitle", "Sharing through the Discord app on this computer"]
                username.isNotBlank() -> DesktopStrings.format(
                    "d_discord_sharing_as",
                    username,
                    fallback = "Sharing as @%1\$s",
                )
                else -> null
            },
            checked = rpcEnabled && connected,
            enabled = connected,
            iconPainter = painterResource(SharedRes.drawable.ic_discord),
            onCheckedChange = DesktopDiscordRpc::setEnabled,
        )
        DesktopCardRule(alwaysVisible = true)
        PanelSwitchRow(
            title = DesktopStrings["lead_with_song", "Lead with the song"],
            subtitle = DesktopStrings["lead_with_song_subtitle", "Puts the title on the bold line instead of the artist"],
            checked = useDetails,
            icon = Icons.AutoMirrored.Rounded.Label,
            onCheckedChange = DesktopDiscordSettings::setUseDetails,
        )
        DesktopCardRule(alwaysVisible = true)
        PanelSwitchRow(
            title = DesktopStrings["show_audio_quality", "Show audio quality"],
            subtitle = DesktopStrings[
                "show_audio_quality_subtitle",
                "Audio quality, sample rate, bitrate and Bit-Perfect status on the presence card",
            ],
            checked = showAudioQuality,
            icon = Icons.Rounded.GraphicEq,
            onCheckedChange = DesktopDiscordSettings::setShowAudioQuality,
        )
        DesktopCardRule(alwaysVisible = true)
        PanelSwitchRow(
            title = DesktopStrings["customize_card", "Customize the card"],
            subtitle = DesktopStrings["customize_card_subtitle", "Status, wording and both buttons"],
            checked = advanced,
            icon = Icons.Rounded.Tune,
            onCheckedChange = DesktopDiscordSettings::setAdvancedMode,
        )
    }

    AnimatedVisibility(visible = advanced) {
        Column(Modifier.fillMaxWidth()) {
            PanelGroup(header = DesktopStrings["presence", "Presence"]) {
                PanelValueRow(
                    title = DesktopStrings["status", "Status"],
                    value = DesktopDiscordSettings.statusLabel(status),
                    icon = Icons.Rounded.RadioButtonChecked,
                ) {
                    onChoose(
                        DiscordChoice(
                            title = DesktopStrings["status", "Status"],
                            message = DesktopStrings["status_dialog_message", "What your account shows while presence is active."],
                            options = DesktopDiscordSettings.statuses,
                            selected = { status },
                            onSelect = DesktopDiscordSettings::setStatus,
                        ),
                    )
                }
                DesktopCardRule(alwaysVisible = true)
                PanelValueRow(
                    title = DesktopStrings["activity", "Activity"],
                    value = DesktopDiscordSettings.activityLabel(activityType),
                    icon = Icons.Rounded.Tune,
                ) {
                    onChoose(
                        DiscordChoice(
                            title = DesktopStrings["activity", "Activity"],
                            message = DesktopStrings["activity_dialog_message", "The verb shown above the card."],
                            options = DesktopDiscordSettings.activities,
                            selected = { activityType },
                            onSelect = DesktopDiscordSettings::setActivityType,
                        ),
                    )
                }
                DesktopCardRule(alwaysVisible = true)
                PanelValueRow(
                    title = DesktopStrings["name", "Name"],
                    value = activityName.ifEmpty { DesktopDiscordSettings.APP_NAME },
                    icon = Icons.AutoMirrored.Rounded.Label,
                ) {
                    onEdit(
                        DiscordField(
                            title = DesktopStrings["name", "Name"],
                            message = DesktopStrings.format(
                                "d_what_follows_the_verb_on_the_profile",
                                DesktopDiscordSettings.APP_NAME,
                                fallback = "What follows the verb on the profile. " +
                                    "Leave it empty to use %1\$s.",
                            ),
                            placeholder = DesktopDiscordSettings.APP_NAME,
                            initial = { activityName },
                            onSave = DesktopDiscordSettings::setActivityName,
                        ),
                    )
                }
            }

            PanelGroup(
                header = DesktopStrings["buttons", "Buttons"],
                footer = DesktopStrings[
                    "d_discord_buttons_footer",
                    "{song_name}, {artist_name} and {album_name} are replaced with the track. The first button opens the track link when available and the second opens this project.",
                ],
            ) {
                PanelSwitchRow(
                    title = DesktopStrings["first_button", "First button"],
                    subtitle = button1Text.ifEmpty { DesktopDiscordSettings.DEFAULT_BUTTON_1 },
                    checked = button1Visible,
                    icon = Icons.Rounded.SmartButton,
                    onCheckedChange = DesktopDiscordSettings::setButton1Visible,
                    onClick = {
                        onEdit(
                            DiscordField(
                                title = DesktopStrings["first_button", "First button"],
                                message = DesktopStrings["discord_button_variables", "{song_name}, {artist_name} and {album_name} are replaced with the current track."],
                                placeholder = DesktopDiscordSettings.DEFAULT_BUTTON_1,
                                initial = { button1Text },
                                onSave = DesktopDiscordSettings::setButton1Text,
                            ),
                        )
                    },
                )
                DesktopCardRule(alwaysVisible = true)
                PanelSwitchRow(
                    title = DesktopStrings["second_button", "Second button"],
                    subtitle = button2Text.ifEmpty { DesktopDiscordSettings.DEFAULT_BUTTON_2 },
                    checked = button2Visible,
                    icon = Icons.Rounded.SmartButton,
                    onCheckedChange = DesktopDiscordSettings::setButton2Visible,
                    onClick = {
                        onEdit(
                            DiscordField(
                                title = DesktopStrings["second_button", "Second button"],
                                message = DesktopStrings["discord_button_variables", "{song_name}, {artist_name} and {album_name} are replaced with the current track."],
                                placeholder = DesktopDiscordSettings.DEFAULT_BUTTON_2,
                                initial = { button2Text },
                                onSave = DesktopDiscordSettings::setButton2Text,
                            ),
                        )
                    },
                )
            }
        }
    }

    PanelGroup(
        header = DesktopStrings["preview", "Preview"],
        boxed = true,
        footer = if (song == null) DesktopStrings["play_to_preview", "Play something to fill in the preview."] else null,
    ) {
        RichPresencePreview(
            song = song,
            positionMs = positionMs,
            durationMs = durationMs,
            playerPosition = playerPosition,
            isPlaying = isPlaying,
            playbackSpeed = playbackSpeed,
            heading = activityName.ifEmpty { DesktopDiscordSettings.APP_NAME },
            verb = DesktopDiscordSettings.activityVerb(activityType),
            useDetails = useDetails,
            audioQuality = desktopAudioQualityLine(nerdStats, bitPerfectStatus).takeIf { showAudioQuality },
            button1Text = button1Text,
            button1Visible = button1Visible,
            button2Text = button2Text,
            button2Visible = button2Visible,
        )
    }
}

@Composable
private fun ScrobblingSection(onOpenLastfm: () -> Unit, onOpenListenBrainz: () -> Unit) {
    val lastfmEnabled by DesktopScrobbleSettings.lastfmEnabled.collectAsState()
    val lastfmUser by DesktopScrobbleSettings.lastfmUsername.collectAsState()
    val lastfmSession by DesktopScrobbleSettings.lastfmSessionKey.collectAsState()
    val lbEnabled by DesktopScrobbleSettings.listenBrainzEnabled.collectAsState()
    val lbToken by DesktopScrobbleSettings.listenBrainzToken.collectAsState()
    val signedIn = lastfmSession.isNotBlank()

    PanelGroup(
        header = "Scrobbling",
        footer = "Scrobble your listens to Last.fm and ListenBrainz.",
    ) {
        PanelSwitchRow(
            title = "ListenBrainz",
            subtitle = if (lbEnabled && lbToken.isNotBlank()) "Connected" else "Enter a token to enable",
            checked = lbEnabled,
            onCheckedChange = { checked ->
                if (checked && lbToken.isBlank()) onOpenListenBrainz()
                else DesktopScrobbleSettings.setListenBrainzEnabled(checked)
            },
            onClick = onOpenListenBrainz,
        )
        if (lbEnabled && lbToken.isNotBlank()) {
            DesktopCardRule(alwaysVisible = true)
            val primaryOnly by DesktopScrobbleSettings.listenBrainzPrimaryArtistOnly.collectAsState()
            PanelSwitchRow(
                title = DesktopStrings["scrobble_primary_artist_only", "Only scrobble primary artist"],
                subtitle = DesktopStrings["scrobble_primary_artist_only_subtitle", "Use the first artist when a track credits multiple artists"],
                checked = primaryOnly,
                onCheckedChange = DesktopScrobbleSettings::setListenBrainzPrimaryArtistOnly,
            )
        }
        DesktopCardRule(alwaysVisible = true)
        PanelSwitchRow(
            title = "Last.fm",
            // No API-key gate: a build without baked-in credentials asks for the
            // listener's own key and secret in the sign-in dialog instead.
            subtitle = when {
                signedIn -> "Signed in as $lastfmUser"
                else -> "Tap to sign in"
            },
            checked = lastfmEnabled,
            onCheckedChange = { checked ->
                if (checked && !signedIn) onOpenLastfm() else DesktopScrobbleSettings.setLastfmEnabled(checked)
            },
            onClick = { if (signedIn) DesktopScrobbleSettings.signOutOfLastfm() else onOpenLastfm() },
        )
        if (lastfmEnabled && signedIn) {
            val scrobble by DesktopScrobbleSettings.lastfmScrobble.collectAsState()
            val nowPlaying by DesktopScrobbleSettings.lastfmNowPlaying.collectAsState()
            val primaryOnly by DesktopScrobbleSettings.lastfmPrimaryArtistOnly.collectAsState()
            DesktopCardRule(alwaysVisible = true)
            PanelSwitchRow(
                title = DesktopStrings["scrobble_tracks", "Scrobble tracks"],
                subtitle = DesktopStrings["scrobble_tracks_subtitle", "Log plays to your Last.fm timeline"],
                checked = scrobble,
                onCheckedChange = DesktopScrobbleSettings::setLastfmScrobble,
            )
            DesktopCardRule(alwaysVisible = true)
            PanelSwitchRow(
                title = DesktopStrings["scrobble_primary_artist_only", "Only scrobble primary artist"],
                subtitle = DesktopStrings["scrobble_primary_artist_only_subtitle", "Use the first artist when a track credits multiple artists"],
                checked = primaryOnly,
                onCheckedChange = DesktopScrobbleSettings::setLastfmPrimaryArtistOnly,
            )
            DesktopCardRule(alwaysVisible = true)
            PanelSwitchRow(
                title = DesktopStrings["now_playing", "Now playing"],
                subtitle = DesktopStrings["lastfm_now_playing_subtitle", "Update Last.fm with what you are listening to"],
                checked = nowPlaying,
                onCheckedChange = DesktopScrobbleSettings::setLastfmNowPlaying,
            )
        }
    }

    if (lastfmEnabled && signedIn) {
        val minDuration by DesktopScrobbleSettings.minDuration.collectAsState()
        val delayPercent by DesktopScrobbleSettings.delayPercent.collectAsState()
        val delaySeconds by DesktopScrobbleSettings.delaySeconds.collectAsState()
        PanelGroup(header = "Scrobble timing") {
            PanelSliderRow(
                "Minimum song duration",
                "Shorter songs will not scrobble",
                "${minDuration}s",
                minDuration.toFloat(),
                15f..120f,
                20,
            ) { DesktopScrobbleSettings.setMinDuration(it.roundToInt()) }
            DesktopCardRule(alwaysVisible = true)
            PanelSliderRow(
                "Scrobble delay",
                "How far into a song to scrobble it",
                "${(delayPercent * 100).roundToInt()}%",
                delayPercent,
                0.1f..1.0f,
                8,
            ) { DesktopScrobbleSettings.setDelayPercent(it) }
            DesktopCardRule(alwaysVisible = true)
            PanelSliderRow(
                "Maximum delay",
                "Maximum scrobble delay in seconds",
                "${delaySeconds}s",
                delaySeconds.toFloat(),
                30f..300f,
                26,
            ) { DesktopScrobbleSettings.setDelaySeconds(it.roundToInt()) }
        }
    }
}

/** What Discord will draw, so the switches above can be judged without leaving. */
@Composable
private fun RichPresencePreview(
    song: Song?,
    positionMs: Long,
    durationMs: Long,
    playerPosition: PlaybackPosition?,
    isPlaying: Boolean,
    playbackSpeed: Float,
    heading: String,
    verb: String,
    useDetails: Boolean,
    audioQuality: String?,
    button1Text: String,
    button1Visible: Boolean,
    button2Text: String,
    button2Visible: Boolean,
) {
    val title = song?.title ?: DesktopStrings["widget_preview_title", "Song title"]
    val artist = song?.artist ?: DesktopStrings["widget_preview_artist", "Artist"]
    var livePositionMs by remember(song?.videoId, durationMs) {
        mutableLongStateOf(playerPosition?.positionMs ?: positionMs)
    }
    LaunchedEffect(
        song?.videoId,
        isPlaying,
        durationMs,
        playbackSpeed,
        playerPosition,
        playerPosition?.positionMs,
        playerPosition?.seeks,
        positionMs,
    ) {
        while (true) {
            val basePos = playerPosition?.positionMs ?: positionMs
            val sampledAt = playerPosition?.sampledAtNanos ?: 0L
            val elapsedMs = if (isPlaying && sampledAt > 0L && playerPosition?.advancing != false) {
                (((System.nanoTime() - sampledAt).coerceAtLeast(0L) / 1_000_000L) * playbackSpeed).toLong()
            } else {
                0L
            }
            val next = basePos + elapsedMs
            livePositionMs = if (durationMs > 0L) next.coerceIn(0L, durationMs) else next.coerceAtLeast(0L)
            if (!isPlaying) break
            delay(250L)
        }
    }
    var resolvedWatchUrl by remember(song?.videoId) {
        mutableStateOf(song?.let { DesktopDiscordRpc.resolveWatchUrl(it) })
    }
    LaunchedEffect(song?.videoId) {
        val current = song ?: run {
            resolvedWatchUrl = null
            return@LaunchedEffect
        }
        val initial = DesktopDiscordRpc.resolveWatchUrl(current)
        if (initial != null) {
            resolvedWatchUrl = initial
            return@LaunchedEffect
        }
        val ref = DesktopExtensionSource.parseTrack(current.videoId) ?: return@LaunchedEffect
        DesktopExtensionSource.fetchTrackMetadata(ref.extId, ref.trackId)
        resolvedWatchUrl = DesktopDiscordRpc.resolveWatchUrl(current)
    }

    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            "$verb $heading".uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.W700,
            color = DesktopInk,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top) {
            val shape = RoundedCornerShape(6.dp)
            if (song?.thumbnailUrl != null) {
                DesktopArtwork(song.thumbnailUrl, Modifier.size(84.dp).clip(shape), px = 240)
            } else {
                Box(Modifier.size(84.dp).clip(shape).background(DesktopDivider))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                // Discord bolds whichever line the display type names, which is
                // the whole point of "Lead with the song".
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    fontWeight = if (useDetails) FontWeight.W700 else FontWeight.W400,
                    color = DesktopInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    artist,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    fontWeight = if (useDetails) FontWeight.W400 else FontWeight.W700,
                    color = DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                audioQuality?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                DiscordPreviewProgressLine(positionMs = livePositionMs, durationMs = durationMs)
            }
        }
        val resolveLabel = { raw: String, fallback: String ->
            val template = raw.ifEmpty { fallback }
            DesktopDiscordSettings.resolveVariables(template, title, artist, song?.albumName)
        }
        if (button1Visible) {
            val url1 = resolvedWatchUrl
            Spacer(Modifier.height(12.dp))
            PreviewButton(
                label = resolveLabel(button1Text, DesktopDiscordSettings.DEFAULT_BUTTON_1),
                enabled = url1 != null,
                onClick = { url1?.let(DesktopExternalLinks::open) },
            )
        }
        if (button2Visible) {
            Spacer(Modifier.height(8.dp))
            PreviewButton(
                label = resolveLabel(button2Text, DesktopDiscordSettings.DEFAULT_BUTTON_2),
                enabled = true,
                onClick = { DesktopExternalLinks.open(DesktopDiscordSettings.PROJECT_URL) },
            )
        }
    }
}

@Composable
private fun DiscordPreviewProgressLine(positionMs: Long, durationMs: Long) {
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(DesktopInk.copy(alpha = 0.14f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .background(DesktopAccent),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatPreviewClock(positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = DesktopSecondary,
            )
            Text(
                text = formatPreviewClock(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = DesktopSecondary,
            )
        }
    }
}

private fun formatPreviewClock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.ROOT, total / 60L, total % 60L)
}

@Composable
private fun PreviewButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(DesktopInk.copy(alpha = if (enabled) 0.10f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = DesktopInk.copy(alpha = if (enabled) 1f else 0.45f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private class DiscordChoice(
    val title: String,
    val message: String,
    val options: List<DesktopDiscordSettings.Choice>,
    val selected: () -> String,
    val onSelect: (String) -> Unit,
)

private class DiscordField(
    val title: String,
    val message: String,
    val placeholder: String,
    val initial: () -> String,
    val onSave: (String) -> Unit,
)

@Composable
private fun PanelGroup(
    header: String? = null,
    footer: String? = null,
    /** Keeps its box on a page too — the preview, which is a picture of a card. */
    boxed: Boolean = false,
    content: @Composable () -> Unit,
) {
    val page = LocalDesktopPanelIsPage.current
    if (page) {
        DesktopGroupedCard(
            header = header,
            footer = footer,
            topSpacing = if (header != null) 20.dp else 14.dp,
        ) {
            content()
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(horizontal = panelInset(16.dp))) {
            header?.let {
                Text(
                    it.uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopSecondary,
                    modifier = Modifier.padding(start = panelInset(6.dp), top = 14.dp, bottom = 6.dp),
                )
            }
            Column(
                if (page && !boxed) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().desktopCardInset(RoundedCornerShape(12.dp)),
            ) { content() }
            footer?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    modifier = Modifier.padding(start = panelInset(6.dp), end = panelInset(6.dp), top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PanelRowLeadingIcon(
    icon: ImageVector?,
    iconPainter: Painter?,
    enabled: Boolean,
) {
    if (icon == null && iconPainter == null) return
    val tint = if (enabled) DesktopSecondary else DesktopSecondary.copy(alpha = 0.5f)
    if (iconPainter != null) {
        Icon(
            painter = iconPainter,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    } else if (icon != null) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
    Spacer(Modifier.width(14.dp))
}

@Composable
private fun PanelSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    onClick: (() -> Unit)? = null,
) {
    val page = LocalDesktopPanelIsPage.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
            .desktopGlassPress(RectangleShape, interactionSource = interaction, enabled = enabled, pressScale = 0.992f, hoverScale = 1f)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                onClick?.invoke() ?: onCheckedChange(!checked)
            }
            .heightIn(min = if (page) 52.dp else 44.dp)
            .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = if (page) 12.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelRowLeadingIcon(icon = icon, iconPainter = iconPainter, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) DesktopInk else DesktopSecondary, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, colors = desktopSwitchColors())
    }
}

@Composable
private fun PanelValueRow(
    title: String,
    value: String,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    onClick: () -> Unit,
) {
    val page = LocalDesktopPanelIsPage.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
            .desktopGlassPress(RectangleShape, interactionSource = interaction, pressScale = 0.992f, hoverScale = 1f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = if (page) 52.dp else 44.dp)
            .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelRowLeadingIcon(icon = icon, iconPainter = iconPainter, enabled = true)
        Text(title, color = DesktopInk, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, color = DesktopSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PanelActionRow(title: String, subtitle: String, destructive: Boolean, onClick: () -> Unit) {
    val page = LocalDesktopPanelIsPage.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (page) Modifier.desktopHoverFill(corner = 0.dp) else Modifier)
            .desktopGlassPress(RectangleShape, interactionSource = interaction, pressScale = 0.992f, hoverScale = 1f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = if (page) 52.dp else 44.dp)
            .padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = if (page) 12.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (destructive) DesktopDestructive else DesktopInk, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
        }
    }
}

@Composable
private fun PanelSliderRow(
    title: String,
    subtitle: String,
    readout: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    val page = LocalDesktopPanelIsPage.current
    Column(Modifier.fillMaxWidth().padding(horizontal = if (page) 16.dp else panelInset(14.dp), vertical = if (page) 11.dp else 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = DesktopInk, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
            }
            Text(readout, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
        }
        DesktopBareSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth().height(26.dp),
        )
    }
}

/** One-of-several, the shape Android's `ChoiceAlert` has. */
@Composable
internal fun DesktopChoiceDialog(
    title: String,
    message: String,
    options: List<DesktopDiscordSettings.Choice>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 380, popup = true) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DesktopInk)
            Text(
                message,
                modifier = Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
            )
        }
        options.forEach { option ->
            DesktopCardRule(alwaysVisible = true)
            val rowInteraction = remember(option.id) { MutableInteractionSource() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .desktopHoverFill(corner = 0.dp)
                    .desktopGlassPress(RectangleShape, interactionSource = rowInteraction, pressScale = 0.99f, hoverScale = 1f)
                    .clickable(interactionSource = rowInteraction, indication = null) { onSelect(option.id) }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(option.label, color = DesktopInk)
                    Text(option.detail, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                }
                if (option.id == selected) {
                    Icon(BitChordIcons.Check, DesktopStrings["selected", "Selected"], tint = DesktopAccent, modifier = Modifier.size(18.dp))
                }
            }
        }
        DesktopCardRule(alwaysVisible = true)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.End) {
            DesktopGlassPillButton(
                text = DesktopStrings["cancel", "Cancel"],
                onClick = onDismiss,
            )
        }
    }
}
