package com.music.bitchord.desktop

import java.net.CookieHandler
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import javafx.animation.PauseTransition
import javafx.application.Platform
import javafx.concurrent.Worker
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Cursor
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.web.WebEngine
import javafx.scene.web.WebView
import javafx.stage.Stage
import javafx.util.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * In-app sign-in, as Android does it: the provider's own web login in a WebView, and the session read
 * from that WebView's cookie jar. The WebView is JavaFX's, the one BotGuard already runs in, so this
 * needs no browser installed, decrypts nothing, and is the same on Windows, macOS and Linux.
 *
 * YouTube Music waits for "Use this profile", as the phone does, so a multi-channel account can pick
 * its identity on the page first. Spotify is taken the moment `sp_dc` is set: JavaFX's WebKit has no
 * DRM, so Spotify's web player fails to start, and closing before it shows is what the phone does
 * too.
 */
internal object DesktopWebSignIn {

    enum class Service(val title: String, val startUrl: String, val cookieUrl: String) {
        YOUTUBE_MUSIC(
            "Sign in to YouTube Music",
            "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true" +
                "&continue=https%3A%2F%2Fmusic.youtube.com%2F",
            "https://music.youtube.com/",
        ),
        SPOTIFY(
            "Sign in to Spotify",
            "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
            "https://open.spotify.com/",
        ),
        DISCORD(
            "Sign in to Discord",
            "https://discord.com/login",
            "https://discord.com/",
        ),
    }

    /** Whether a sign-in window can be shown at all: it needs the JavaFX toolkit. */
    val available: Boolean get() = DesktopPoTokenWebView.available

    /** The music.youtube.com `Cookie` header, once the listener confirms the profile. */
    suspend fun captureYouTube(): String = capture(Service.YOUTUBE_MUSIC)

    /** The `sp_dc` cookie's value, taken as soon as Spotify sets it. */
    suspend fun captureSpotify(): String = capture(Service.SPOTIFY)

    /** The Discord account token captured from `localStorage.token` after signing in. */
    suspend fun captureDiscord(): String = capture(Service.DISCORD)

    private suspend fun capture(service: Service): String {
        check(available) { "This desktop cannot show a sign-in window (JavaFX did not start)." }
        return suspendCancellableCoroutine { continuation ->
            Platform.runLater {
                val window = SignInWindow(service) { result ->
                    if (continuation.isActive) continuation.resumeWith(result)
                }
                continuation.invokeOnCancellation { Platform.runLater(window::cancel) }
                window.show()
            }
        }
    }

    private const val SPOTIFY_COOKIE = "sp_dc"
    private const val MAX_DISCORD_TOKEN_ATTEMPTS = 20
    private const val DISCORD_TOKEN_SNIPPET = """
        (function () {
          try {
            var frame = document.createElement('iframe');
            document.body.appendChild(frame);
            var token = frame.contentWindow.localStorage.token;
            document.body.removeChild(frame);
            return typeof token === 'string' ? token : '';
          } catch (e) {
            return '';
          }
        })()
    """

    /** The cookies [service] would send, as a `Cookie` header value. */
    private fun cookies(service: Service): String = runCatching {
        CookieHandler.getDefault().get(URI(service.cookieUrl), emptyMap())["Cookie"].orEmpty().joinToString("; ")
    }.getOrDefault("")

    private fun youtubeSession(): String? =
        cookies(Service.YOUTUBE_MUSIC).takeIf(DesktopBrowserCookies::hasSigningSecret)

    private fun spotifySession(): String? = cookies(Service.SPOTIFY).split(';')
        .map(String::trim)
        .firstOrNull { it.substringBefore('=') == SPOTIFY_COOKIE }
        ?.substringAfter('=')
        ?.takeIf(String::isNotBlank)

    /** One sign-in: a window that resolves [finish] once, with the session or a cancellation. */
    private class SignInWindow(
        private val service: Service,
        private val finish: (Result<String>) -> Unit,
    ) {
        private val stage = Stage()
        private val root = BorderPane()
        private val confirm = Button("Use this profile")
        // The page's host, since the window has no address bar to show it.
        private val where = Label().apply {
            style = "-fx-text-fill: #B4B7C2; -fx-font-size: 12px; -fx-padding: 0 6 0 0;"
        }
        private var view: WebView? = null
        private var storage: Path? = null
        private var discordPoll: PauseTransition? = null
        private var discordAttempts = 0
        private var done = false

        init {
            stage.title = service.title
            val startOver = Button("Start over").apply {
                cursor = Cursor.HAND
                val idleStyle = buttonStyle(
                    bg = "#272732",
                    fg = "#F2F2F7",
                    border = "#3E3E4D",
                    bold = false,
                    horizontalPad = 14,
                )
                val hoverStyle = buttonStyle(
                    bg = "#343442",
                    fg = "#FFFFFF",
                    border = "#555568",
                    bold = false,
                    horizontalPad = 14,
                )
                style = idleStyle
                hoverProperty().addListener { _, _, hovered ->
                    style = if (hovered) hoverStyle else idleStyle
                }
                setOnAction { load() }
            }
            val bar = HBox(10.0, startOver, Region().also { HBox.setHgrow(it, Priority.ALWAYS) }, where).apply {
                alignment = Pos.CENTER_LEFT
                padding = Insets(10.0, 12.0, 10.0, 12.0)
                style = "-fx-background-color: #16161C; -fx-border-color: #2C2C36; -fx-border-width: 1 0 0 0;"
            }
            if (service == Service.YOUTUBE_MUSIC) {
                confirm.isDefaultButton = true
                fun refreshConfirmStyle() {
                    val disabled = confirm.isDisable
                    val hovered = confirm.isHover
                    confirm.cursor = if (disabled) Cursor.DEFAULT else Cursor.HAND
                    confirm.style = when {
                        disabled -> buttonStyle(
                            bg = "#252530",
                            fg = "#9EA2B0",
                            border = "#3B3B48",
                            bold = true,
                            horizontalPad = 16,
                        )
                        hovered -> buttonStyle(
                            bg = "#FF4769",
                            fg = "#FFFFFF",
                            border = "#FF708B",
                            bold = true,
                            horizontalPad = 16,
                        )
                        else -> buttonStyle(
                            bg = "#FF2D55",
                            fg = "#FFFFFF",
                            border = "#FF5575",
                            bold = true,
                            horizontalPad = 16,
                        )
                    }
                }
                confirm.disabledProperty().addListener { _, _, _ -> refreshConfirmStyle() }
                confirm.hoverProperty().addListener { _, _, _ -> refreshConfirmStyle() }
                refreshConfirmStyle()
                confirm.setOnAction { youtubeSession()?.let { complete(Result.success(it)) } }
                bar.children += confirm
            }
            root.bottom = bar
            stage.scene = Scene(root, 480.0, 760.0)
            // Closing the window is the listener cancelling.
            stage.setOnHidden { cancel() }
            load()
        }

        fun show() = stage.show()

        fun cancel() = complete(Result.failure(CancellationException("sign-in window closed")))

        /**
         * A clean start: an empty cookie jar and a new WebView with storage of its own. Clearing only
         * the cookies is not enough to change account — Spotify also remembers the login in web
         * storage — and starting over is how the listener picks another Google, Facebook or Apple
         * account.
         */
        private fun load() {
            discard()
            DesktopWebCookies.reset()
            val folder = Files.createTempDirectory("bitchord-sign-in-").also { storage = it }
            val next = WebView().also { view = it }
            val engine = next.engine
            engine.userDataDirectory = folder.toFile()
            if (service == Service.DISCORD) {
                // Discord flags JavaFX WebView tokens cleanly if left stripped to standard WebKit/Safari.
                engine.userAgent = engine.userAgent
                    ?.replace(Regex("""JavaFX/\S+\s*"""), "")
                    ?.replace("  ", " ")
                    ?.trim()
                    .orEmpty()
            }
            discordAttempts = 0
            engine.locationProperty().addListener { _, _, url ->
                where.text = hostOf(url)
                if (service == Service.DISCORD && view === next) {
                    onPage(url.orEmpty())
                }
            }
            engine.loadWorker.stateProperty().addListener { _, _, state ->
                if (state == Worker.State.SUCCEEDED && view === next) onPage(engine.location.orEmpty())
            }
            confirm.isDisable = true
            root.center = next
            engine.load(service.startUrl)
        }

        private fun onPage(url: String) {
            when (service) {
                // Reaching YouTube Music only enables confirming: a multi-channel login may still be
                // choosing its identity on this page.
                Service.YOUTUBE_MUSIC ->
                    confirm.isDisable = !url.startsWith("https://music.youtube.com") || youtubeSession() == null
                Service.SPOTIFY -> if (url.startsWith("https://open.spotify.com")) {
                    spotifySession()?.let { complete(Result.success(it)) }
                }
                Service.DISCORD -> if (isDiscordSignedIn(url)) {
                    harvestDiscordToken()
                }
            }
        }

        private fun isDiscordSignedIn(url: String): Boolean =
            url.startsWith("https://discord.com/") &&
                !url.contains("/login") &&
                !url.contains("/register") &&
                !url.contains("/handoff") &&
                !url.contains("/oauth2")

        private fun harvestDiscordToken() {
            if (done) return
            val activeView = view ?: return
            val engine: WebEngine = activeView.engine
            val raw = runCatching { engine.executeScript(DISCORD_TOKEN_SNIPPET)?.toString() }.getOrNull()
            val token = raw
                ?.trim()
                ?.removeSurrounding("\"")
                ?.takeIf { it.isNotBlank() && it != "null" && it != "undefined" }
            if (token != null) {
                complete(Result.success(token))
                return
            }
            if (discordAttempts >= MAX_DISCORD_TOKEN_ATTEMPTS) return
            discordAttempts++
            discordPoll?.stop()
            discordPoll = PauseTransition(Duration.millis(450.0)).apply {
                setOnFinished {
                    if (!done && view === activeView && isDiscordSignedIn(engine.location.orEmpty())) {
                        harvestDiscordToken()
                    }
                }
                play()
            }
        }

        private fun complete(result: Result<String>) {
            if (done) return
            done = true
            if (result.isSuccess) DesktopTrackLog.log("sign-in: ${service.name} session captured in the sign-in window")
            stage.close()
            discard()
            // BitChord keeps its own copy of the session; the window's goes with it.
            DesktopWebCookies.reset()
            finish(result)
        }

        private fun hostOf(url: String): String = runCatching { URI(url).host }.getOrNull().orEmpty()

        private fun buttonStyle(
            bg: String,
            fg: String,
            border: String,
            bold: Boolean,
            horizontalPad: Int,
        ): String =
            "-fx-opacity: 1.0; " +
                "-fx-background-color: $bg; " +
                "-fx-text-fill: $fg; " +
                "-fx-border-color: $border; " +
                "-fx-border-width: 1; " +
                "-fx-border-radius: 8; " +
                "-fx-background-radius: 8; " +
                "-fx-font-size: 12.5px; " +
                "-fx-font-weight: ${if (bold) "700" else "600"}; " +
                "-fx-padding: 7 $horizontalPad 7 $horizontalPad;"

        /** Stops the current page and deletes its storage. */
        private fun discard() {
            discordPoll?.stop()
            discordPoll = null
            view?.engine?.load("about:blank")
            view = null
            storage?.toFile()?.let { folder ->
                if (!folder.deleteRecursively()) {
                    // The page may still hold its files open for a moment. Retry as the app exits;
                    // a hard kill still leaves the folder behind.
                    DesktopTrackLog.log("sign-in: could not delete ${folder.name} yet; removing it at exit")
                    Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() })
                }
            }
            storage = null
        }
    }
}

/**
 * The cookie jar every JavaFX WebView in the app uses, installed before the first one exists.
 *
 * JavaFX's HTTP2Loader builds one HttpClient with whatever [CookieHandler.getDefault] is at its first
 * request and keeps it, so replacing the default afterwards changes nothing for the WebView. This
 * wrapper stays the default and [reset] swaps what is inside it. The jar inside is JavaFX's own:
 * `java.net.CookieManager` drops cookies Spotify's login depends on.
 */
internal object DesktopWebCookies : CookieHandler() {
    @Volatile
    private var jar: CookieHandler = com.sun.webkit.network.CookieManager()

    fun install() = setDefault(this)

    fun reset() {
        jar = com.sun.webkit.network.CookieManager()
    }

    override fun get(uri: URI, requestHeaders: Map<String, List<String>>): Map<String, List<String>> =
        jar.get(uri, requestHeaders)

    override fun put(uri: URI, responseHeaders: Map<String, List<String>>) = jar.put(uri, responseHeaders)
}
