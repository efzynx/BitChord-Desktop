package com.music.bitchord.desktop

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.awt.Desktop
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates interactive browser verification (`VERIFY_REQUIRED`) for BYO extensions declaring
 * `signedSession` using the system browser (required for Cloudflare Turnstile) and receiving the
 * `mornye://session-grant` callback via OS scheme relay, single-instance IPC, or manual paste.
 */
internal object DesktopExtensionAuth {
    internal data class VerificationPrompt(
        val extId: String,
        val extName: String,
        val authUrl: String,
    )

    private val lastPromptedMs = ConcurrentHashMap<String, Long>()
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<Result<DesktopExtensionGrantResult?>>>()
    private val pendingGrants = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val _completions = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val completions: SharedFlow<String> = _completions.asSharedFlow()
    private val _activePrompt = MutableStateFlow<VerificationPrompt?>(null)
    val activePrompt: StateFlow<VerificationPrompt?> = _activePrompt.asStateFlow()
    private const val PROMPT_COOLDOWN_MS = 30_000L
    internal const val MORNYE_CALLBACK_URL = "mornye://session-grant"
    private const val CALLBACK_DESKTOP_NAME = "bitchord-callback.desktop"

    data class LoopbackHandle(
        val callbackUrl: String,
        val deferredGrant: CompletableDeferred<String>,
        val port: Int,
        private val server: HttpServer,
    ) : AutoCloseable {
        override fun close() {
            runCatching { server.stop(0) }
        }
    }

    fun startLoopbackServer(host: String = "127.0.0.1"): LoopbackHandle {
        val server = HttpServer.create(InetSocketAddress(host, 0), 0)
        val port = server.address.port
        val callbackUrl = "http://$host:$port/callback"
        val deferred = CompletableDeferred<String>()
        server.createContext("/callback") { exchange ->
            val rawQuery = exchange.requestURI.rawQuery.orEmpty()
            val params = parseQueryParams(rawQuery)
            val grant = params["url"]?.let(::extractGrantFromUrl) ?: extractGrantFromQuery(rawQuery)
            val html = if (!grant.isNullOrBlank()) {
                deferred.complete(grant)
                "<!doctype html><html><body style=\"font-family:sans-serif;padding:32px\">" +
                    "<h2>BitChord Desktop</h2><p>Session verified. You may close this tab.</p></body></html>"
            } else {
                "<!doctype html><html><body style=\"font-family:sans-serif;padding:32px\">" +
                    "<h2>BitChord Desktop</h2><p id=\"msg\">Completing verification...</p>" +
                    "<script>(function(){var h=window.location.hash||'';if(h.length>1){" +
                    "window.location.replace('/callback?'+h.substring(1));}else{" +
                    "document.getElementById('msg').textContent='Verification callback missing grant parameter.';}})();</script>" +
                    "</body></html>"
            }
            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(if (!grant.isNullOrBlank()) 200 else 400, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return LoopbackHandle(callbackUrl, deferred, port, server)
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        return rawQuery.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8).lowercase()
            val value = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8).trim()
            key to value
        }.toMap()
    }

    internal fun extractGrantFromQuery(rawQuery: String): String? {
        val params = parseQueryParams(rawQuery)
        if (params.isEmpty()) return null
        return listOf("grant", "session_grant", "token", "grant_token", "code")
            .firstNotNullOfOrNull { params[it]?.takeIf(String::isNotBlank) }
    }

    internal fun extractGrantFromUrl(rawUrl: String): String? {
        val text = rawUrl.trim()
        if (text.isBlank()) return null
        val qIdx = text.indexOf('?')
        val hIdx = text.indexOf('#')
        val queryPart = when {
            qIdx >= 0 && hIdx > qIdx -> text.substring(qIdx + 1, hIdx)
            qIdx >= 0 -> text.substring(qIdx + 1)
            else -> ""
        }
        extractGrantFromQuery(queryPart)?.let { return it }
        val fragPart = if (hIdx >= 0) text.substring(hIdx + 1) else ""
        extractGrantFromQuery(fragPart.removePrefix("?"))?.let { return it }
        if (!text.contains("://") && !text.contains('=') && !text.contains('/') && text.length >= 12) {
            return text
        }
        return null
    }

    /** Delivers a pasted `mornye://session-grant?...` link or raw grant token to any waiting verification. */
    fun submitManualGrant(rawText: String, extId: String? = null): Boolean {
        val grant = extractGrantFromUrl(rawText) ?: return false
        val targets = if (!extId.isNullOrBlank()) {
            listOfNotNull(pendingGrants[extId])
        } else {
            pendingGrants.values.toList()
        }
        var delivered = false
        for (deferred in targets) {
            if (deferred.complete(grant)) delivered = true
        }
        if (delivered) {
            DesktopTrackLog.log("${extId ?: "extension"}: manual/external grant applied")
        }
        return delivered
    }

    fun cancelVerification(extId: String) {
        pendingGrants.remove(extId)?.cancel()
        inFlight.remove(extId)?.cancel()
        if (_activePrompt.value?.extId.equals(extId, ignoreCase = true)) {
            _activePrompt.value = null
        }
    }

    suspend fun verifyInBrowser(
        extId: String,
        extDir: File,
        explicitAuthUrl: String? = null,
        timeoutMs: Long = 180_000L,
        extName: String = "",
        openUrl: ((String) -> Boolean)? = null,
    ): Result<DesktopExtensionGrantResult?> {
        val existing = inFlight[extId]?.takeIf { it.isActive }
        if (existing != null) {
            return existing.await()
        }
        val task = authScope.async {
            runCatching {
                startLoopbackServer().use { handle ->
                    val useCustomLauncher = openUrl != null
                    val launcher = openUrl ?: ::openSystemBrowser
                    val callbackForPreflight = if (useCustomLauncher) handle.callbackUrl else MORNYE_CALLBACK_URL

                    val authUrl = if (!explicitAuthUrl.isNullOrBlank()) {
                        appendCallbackQuery(explicitAuthUrl, callbackForPreflight)
                    } else {
                        val preflight = DesktopExtensionBridge.sessionPreflight(extDir, callbackForPreflight).getOrThrow()
                        if (!preflight.needsVerification && preflight.authenticated) {
                            _completions.tryEmit(extId)
                            return@use null
                        }
                        preflight.authUrl.takeIf(String::isNotBlank)
                            ?: error("Extension requires verification, but no auth URL was provided")
                    }

                    pendingGrants[extId] = handle.deferredGrant
                    if (!useCustomLauncher) {
                        writeActivePortFile(handle.port)
                        ensureLinuxSchemeRelay()
                        val display = extName.takeIf(String::isNotBlank)
                            ?: DesktopExtensionSource.installedExtension(extId)?.displayName?.takeIf(String::isNotBlank)
                            ?: extId
                        _activePrompt.value = VerificationPrompt(
                            extId = extId,
                            extName = display,
                            authUrl = authUrl,
                        )
                    }
                    try {
                        DesktopTrackLog.log("$extId: opening browser verification")
                        check(launcher(authUrl)) { "Could not open system browser for verification" }
                        lastPromptedMs[extId] = System.currentTimeMillis()
                        val grant = withTimeout(timeoutMs) { handle.deferredGrant.await() }
                        DesktopTrackLog.log("$extId: verification callback received, completing grant")
                        withContext(NonCancellable) {
                            val granted = DesktopExtensionBridge.sessionCompleteGrant(
                                extDir,
                                grant,
                                callbackForPreflight,
                            ).getOrThrow()
                            DesktopTrackLog.log("$extId: session verified (expires=${granted.expiresAt})")
                            _completions.tryEmit(extId)
                            granted
                        }
                    } finally {
                        pendingGrants.remove(extId, handle.deferredGrant)
                        if (!useCustomLauncher) {
                            clearActivePortFileIfMatches(handle.port)
                            if (_activePrompt.value?.extId.equals(extId, ignoreCase = true)) {
                                _activePrompt.value = null
                            }
                        }
                    }
                }
            }.onFailure { err ->
                DesktopTrackLog.log("$extId: verification failed (${err.message})")
            }
        }
        inFlight[extId] = task
        return try {
            task.await()
        } finally {
            inFlight.remove(extId, task)
        }
    }

    fun shouldAutoPrompt(extId: String): Boolean {
        val last = lastPromptedMs[extId] ?: return true
        return System.currentTimeMillis() - last >= PROMPT_COOLDOWN_MS
    }

    internal fun appendCallbackQuery(rawAuthUrl: String, callbackUrl: String): String {
        val uri = runCatching { URI.create(rawAuthUrl) }.getOrNull() ?: return rawAuthUrl
        val query = uri.rawQuery.orEmpty()
        if (query.contains("cb=")) return rawAuthUrl
        val sep = if (query.isBlank()) "?" else "&"
        val encoded = java.net.URLEncoder.encode(callbackUrl, StandardCharsets.UTF_8)
        return "$rawAuthUrl${sep}cb=$encoded"
    }

    private fun portFile(): Path = DesktopSingleInstance.defaultStateDirectory().resolve("auth-callback-port")

    private fun writeActivePortFile(port: Int) {
        runCatching {
            val file = portFile()
            Files.createDirectories(file.parent)
            Files.writeString(file, port.toString(), StandardCharsets.UTF_8)
        }
    }

    private fun clearActivePortFileIfMatches(port: Int) {
        runCatching {
            val file = portFile()
            if (Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).trim() == port.toString()) {
                Files.deleteIfExists(file)
            }
        }
    }

    /**
     * Installs a user-local XDG handler for `mornye://` when unowned so the system browser can
     * automatically hand the `mornye://session-grant?grant=...` redirect back to the running process.
     */
    private fun ensureLinuxSchemeRelay() {
        if (!DesktopPlatform.isLinux) return
        runCatching {
            val existing = ProcessBuilder("xdg-mime", "query", "default", "x-scheme-handler/mornye")
                .redirectErrorStream(true)
                .start()
                .let { proc ->
                    val out = proc.inputStream.bufferedReader().readText().trim()
                    proc.waitFor()
                    out
                }
            if (existing.isNotBlank() && existing != CALLBACK_DESKTOP_NAME) {
                return
            }

            val dataDir = DesktopSingleInstance.defaultStateDirectory()
            Files.createDirectories(dataDir)
            val scriptPath = dataDir.resolve("callback-forwarder.sh")
            val script = """
                #!/usr/bin/env sh
                PORT_FILE="${'$'}{XDG_DATA_HOME:-${'$'}HOME/.local/share}/bitchord/auth-callback-port"
                PORT="${'$'}(cat "${'$'}PORT_FILE" 2>/dev/null || true)"
                [ -n "${'$'}PORT" ] || exit 0
                if command -v curl >/dev/null 2>&1; then
                  exec curl -fsS --get --data-urlencode "url=${'$'}1" "http://127.0.0.1:${'$'}{PORT}/callback" >/dev/null 2>&1
                elif command -v python3 >/dev/null 2>&1; then
                  exec python3 -c 'import sys,urllib.parse,urllib.request; urllib.request.urlopen("http://127.0.0.1:" + sys.argv[1] + "/callback?url=" + urllib.parse.quote(sys.argv[2], safe=""))' "${'$'}PORT" "${'$'}1"
                fi
            """.trimIndent() + "\n"
            Files.writeString(scriptPath, script, StandardCharsets.UTF_8)
            runCatching {
                Files.setPosixFilePermissions(
                    scriptPath,
                    setOf(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                    ),
                )
            }

            val xdgData = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}/.local/share"
            val appsDir = Path.of(xdgData, "applications")
            Files.createDirectories(appsDir)
            val desktopFile = appsDir.resolve(CALLBACK_DESKTOP_NAME)
            val desktopContent = """
                [Desktop Entry]
                Name=BitChord Verification Callback
                Type=Application
                NoDisplay=true
                Exec=${scriptPath.toAbsolutePath()} %u
                MimeType=x-scheme-handler/mornye;x-scheme-handler/spotiflac;
            """.trimIndent() + "\n"
            Files.writeString(desktopFile, desktopContent, StandardCharsets.UTF_8)

            ProcessBuilder("xdg-mime", "default", CALLBACK_DESKTOP_NAME, "x-scheme-handler/mornye")
                .redirectErrorStream(true)
                .start()
                .waitFor()
            runCatching {
                ProcessBuilder("update-desktop-database", appsDir.toAbsolutePath().toString())
                    .redirectErrorStream(true)
                    .start()
                    .waitFor()
            }
        }
    }

    private fun openSystemBrowser(url: String): Boolean {
        if (Desktop.isDesktopSupported()) {
            val desktop = Desktop.getDesktop()
            if (desktop.isSupported(Desktop.Action.BROWSE)) {
                val ok = runCatching { desktop.browse(URI.create(url)) }.isSuccess
                if (ok) return true
            }
        }
        val cmd = when {
            DesktopPlatform.isWindows -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
            DesktopPlatform.isMac -> listOf("open", url)
            else -> listOf("xdg-open", url)
        }
        return runCatching {
            ProcessBuilder(cmd).redirectErrorStream(true).start()
            true
        }.getOrDefault(false)
    }
}
