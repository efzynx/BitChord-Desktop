package com.music.bitchord.desktop

import com.music.bitchord.data.YouTubeAddressFamily
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight desktop internet connectivity monitor.
 *
 * Performs a zero-latency local interface check first, followed by a bounded TCP reachability
 * probe on port 443. When online, two consecutive probe failures (or total loss of active network
 * interfaces) are required before transitioning to offline to avoid UI flicker on brief stalls.
 */
internal object DesktopNetworkMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private var monitorJob: Job? = null

    private val _online = MutableStateFlow(runCatching { hasActiveNetworkInterface() }.getOrDefault(true))
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    /** Test hook to override live socket probing deterministically. */
    @Volatile
    internal var probeOverride: (() -> Boolean)? = null

    /** Test hook to override local network interface inspection. */
    @Volatile
    internal var interfaceOverride: (() -> Boolean)? = null

    @Volatile
    private var currentNetworkKey: String = runCatching { computeActiveNetworkKey() }
        .getOrDefault(YouTubeAddressFamily.UNKNOWN_NETWORK)

    @Volatile
    private var consecutiveFailures = 0

    fun networkKey(): String = currentNetworkKey

    fun start() {
        if (!started.compareAndSet(false, true)) return
        monitorJob = scope.launch {
            // Immediate startup verification so launching offline transitions right away.
            runCheck(immediate = true)
            while (isActive) {
                val intervalMs = if (_online.value) ONLINE_POLL_MS else OFFLINE_POLL_MS
                delay(intervalMs)
                runCheck(immediate = false)
            }
        }
    }

    fun refreshNow() {
        scope.launch {
            _checking.value = true
            try {
                runCheck(immediate = true)
            } finally {
                _checking.value = false
            }
        }
    }

    fun shutdown() {
        started.set(false)
        monitorJob?.cancel()
        monitorJob = null
    }

    /** Evaluates one connectivity cycle and updates [online]. Exposed for unit tests. */
    internal suspend fun runCheck(immediate: Boolean = false): Boolean {
        val detectedKey = runCatching { computeActiveNetworkKey() }
            .getOrDefault(YouTubeAddressFamily.UNKNOWN_NETWORK)
        currentNetworkKey = detectedKey
        val hasIface = runCatching {
            interfaceOverride?.invoke() ?: (detectedKey != YouTubeAddressFamily.UNKNOWN_NETWORK || hasActiveNetworkInterface())
        }.getOrDefault(true)
        if (!hasIface) {
            consecutiveFailures = FAILURE_THRESHOLD
            setOnline(false)
            return false
        }

        val reachable = runCatching {
            probeOverride?.invoke() ?: probeInternet()
        }.getOrDefault(false)

        if (reachable) {
            consecutiveFailures = 0
            setOnline(true)
            return true
        }

        consecutiveFailures++
        if (_online.value && consecutiveFailures < FAILURE_THRESHOLD) {
            if (immediate) {
                // On startup or manual refresh, confirm quickly without waiting a full poll cycle.
                delay(RECHECK_DELAY_MS)
                val secondTry = runCatching {
                    probeOverride?.invoke() ?: probeInternet()
                }.getOrDefault(false)
                if (secondTry) {
                    consecutiveFailures = 0
                    setOnline(true)
                    return true
                }
                consecutiveFailures = FAILURE_THRESHOLD
                setOnline(false)
                return false
            }
            // Wait for the next poll to confirm before flipping offline.
            delay(RECHECK_DELAY_MS)
            val confirm = runCatching {
                probeOverride?.invoke() ?: probeInternet()
            }.getOrDefault(false)
            if (confirm) {
                consecutiveFailures = 0
                setOnline(true)
                return true
            }
        }
        setOnline(false)
        return false
    }

    internal fun resetForTest(initialOnline: Boolean = true) {
        consecutiveFailures = 0
        _online.value = initialOnline
        _checking.value = false
        probeOverride = null
        interfaceOverride = null
    }

    private fun setOnline(next: Boolean) {
        val prev = _online.value
        if (prev != next) {
            _online.value = next
            DesktopTrackLog.log(
                if (next) "network: internet connection restored (online mode)"
                else "network: no internet connection detected (offline mode)",
            )
        }
    }

    internal fun hasActiveNetworkInterface(): Boolean {
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return true
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            val up = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!up) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress && !addr.isAnyLocalAddress) {
                    return true
                }
            }
        }
        return false
    }

    internal fun computeActiveNetworkKey(): String {
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return YouTubeAddressFamily.UNKNOWN_NETWORK
        val descriptors = mutableListOf<String>()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            val up = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!up) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress && !addr.isAnyLocalAddress) {
                    descriptors += "${iface.name}|${addressPrefix(addr)}"
                }
            }
        }
        return hashNetworkDescriptors(descriptors)
    }

    internal fun hashNetworkDescriptors(descriptors: List<String>): String {
        if (descriptors.isEmpty()) return YouTubeAddressFamily.UNKNOWN_NETWORK
        val canonical = descriptors.distinct().sorted().joinToString("\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(16)
    }

    private fun addressPrefix(addr: InetAddress): String {
        val bytes = addr.address
        return when {
            addr is Inet4Address && bytes.size >= 3 ->
                "${bytes[0].toInt() and 0xFF}.${bytes[1].toInt() and 0xFF}.${bytes[2].toInt() and 0xFF}.0/24"
            addr is Inet6Address && bytes.size >= 8 -> (0 until 8 step 2)
                .joinToString(":") { idx ->
                    "%02x%02x".format(bytes[idx].toInt() and 0xFF, bytes[idx + 1].toInt() and 0xFF)
                } + "::/64"
            else -> addr.hostAddress.orEmpty()
        }
    }

    private fun probeInternet(): Boolean {
        for ((host, port) in PROBE_TARGETS) {
            val ok = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), PROBE_TIMEOUT_MS)
                }
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private const val ONLINE_POLL_MS = 8_000L
    private const val OFFLINE_POLL_MS = 4_000L
    private const val RECHECK_DELAY_MS = 1_200L
    private const val PROBE_TIMEOUT_MS = 1_800
    private const val FAILURE_THRESHOLD = 2

    private val PROBE_TARGETS = listOf(
        "1.1.1.1" to 443,
        "8.8.8.8" to 443,
        "music.youtube.com" to 443,
    )
}

/**
 * Separates offline-playable playlists from playlists whose tracks still require internet access.
 *
 * A track is playable offline when it has a verified local file on disk or matches a downloaded /
 * local library entry by `videoId`. Playlists with zero offline-playable tracks are hidden in
 * offline mode, and mixed playlists expose only their offline-playable tracks bound to their
 * on-disk paths without modifying the persisted playlist data.
 */
internal object DesktopOfflinePlaylistFilter {

    fun filterForOffline(
        playlists: List<DesktopPlaylist>,
        downloads: List<Song>,
        localSongs: List<Song>,
        hasSavedFile: (Song) -> Boolean = { DesktopDownloadManager.savedFile(it) != null },
    ): List<DesktopPlaylist> {
        val localById = LinkedHashMap<String, Song>(downloads.size + localSongs.size)
        for (song in downloads) {
            if (song.videoId.isNotBlank() && hasSavedFile(song)) {
                localById[song.videoId] = song
            }
        }
        for (song in localSongs) {
            if (song.videoId.isNotBlank() && song.videoId !in localById && hasSavedFile(song)) {
                localById[song.videoId] = song
            }
        }
        return playlists.mapNotNull { playlist ->
            val playableSongs = playlist.songs.mapNotNull { song ->
                resolveOfflineSong(song, localById, hasSavedFile)
            }
            if (playableSongs.isEmpty()) {
                null
            } else {
                playlist.copy(songs = playableSongs)
            }
        }
    }

    fun resolveOfflineSong(
        song: Song,
        localById: Map<String, Song>,
        hasSavedFile: (Song) -> Boolean = { DesktopDownloadManager.savedFile(it) != null },
    ): Song? {
        if ((song.localPath != null || song.localUri != null) && hasSavedFile(song)) {
            return song
        }
        val match = localById[song.videoId] ?: return null
        return song.copy(
            localPath = match.localPath,
            localUri = match.localUri,
            thumbnailUrl = song.thumbnailUrl ?: match.thumbnailUrl,
            sourceQuality = match.sourceQuality ?: song.sourceQuality,
            sourceHiRes = match.sourceHiRes || song.sourceHiRes,
        )
    }
}
