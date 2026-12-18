# Changelog

All notable changes to **BitChord Desktop** will be documented in this file.

---

## [1.11.12] - 2026-12-18 (Winter & Christmas Edition)

BitChord Desktop v1.11.12 builds on top of the synchronized **v1.11.1** upstream core to introduce a dedicated **Winter & Christmas Edition** featuring calendar-aware seasonal themes, static asymmetric frosted-glass SkSL shaders, configurable snowfall, handcrafted festive decorations across the browse window, Sidebar, Mini Player, and Main Player, plus per-theme advanced customization sliders.

### What's New
- **Seasonal Theme Engine (`Auto` / `Winter` / `Christmas` / `Off`):** Automatically activates **Winter Frost** during December through February and turns off outside winter dates in `Auto` mode, while letting you switch manually to **Winter**, **Christmas**, or **Off** anytime in **Settings -> Appearance**.
- **Winter Frost Shaders & Crystal Ornaments:** Added static, asymmetric SkSL frosted-glass crystallization (`WINTER_FROST_GLASS_SKSL`) and window-pane hoarfrost (`WINDOW_FROST_OVERLAY_SKSL`) paired with delicate top frost drifts and hanging 6-point crystal star ornaments (`DesktopWinterOrnamentsOverlay`) designed to preserve UI legibility.
- **Christmas Cozy Mode & Vector Ornaments:** Added a deep pine, crimson, and candlelit gold palette accompanied by a multi-tier snow-dusted vector Christmas tree (`DesktopChristmasTreeArtwork`), draped fairy-light pine garlands with hanging silk baubles (`DesktopChristmasGarlandBar`), and sidebar pine/holly ornament sprigs (`DesktopSidebarSeasonalDecor`).
- **Snowfall Effect & Main Player Integration:** Added selectable `Off`, `Light`, `Medium`, and `Heavy` snowfall presets tied cleanly to `LocalUiAnimationsActive` (pausing automatically when Reduce Animation is active or the window is hidden), integrated across the main window, Sidebar, Mini Player cards/drawer, and both **Default** and **Turntable** Main Player styles.
- **Advanced Seasonal Controls (`Settings -> Appearance -> Winter & Christmas edition`):** Added an expandable **Advanced settings** panel with independent sliders for **Frost intensity** (`25%–200%`), **Frost area width** (`40%–200%`), **Winter crystal ornaments** (`0%–200%`), **Christmas ornaments & lights** (`0%–200%`), **Festive warmth & glow** (`25%–200%`), and a **Reset to default** action.
- **Full Desktop Localization:** Translated 30 new seasonal UI and advanced settings strings across all 16 supported desktop language XML catalogues.

---

## [1.11.1] - 2026-12-18 (Synced with Upstream BitChord v1.11.1)

BitChord Desktop v1.11.1 synchronizes the shared streaming, network, lyrics, and Home feed core with upstream BitChord **v1.11.1**, while introducing desktop playlist track removal, automatic YouTube account re-sync, synced lyric embedding for lossless downloads, Copy Log playback diagnostics, and an A-Z scrollbar clearance fix.

### What's New
- **Upstream v1.11.1 Core & Streaming Engine (`InnerTubeX 0.14.0`):** Upgraded to Kotlin `2.4.21` and `innertubex:0.14.0` to prevent serving expired stream URLs, recover cleanly from stream drops, race a second source when playback is slow to start, prioritize signed-in (`WEB_REMIX`) streams, and restore additional fallbacks (`VISIONOS_0_1` and `NewPipe`).
- **Automatic Per-Network IPv4 Fallback:** When YouTube refuses every stream on a dual-stack network, BitChord retries over IPv4 and remembers networks that require IPv4 across restarts (`YouTubeAddressFamily`).
- **Two New Music Video Fallbacks:** Added `visionOS` and `NewPipe` video-stream fallbacks in the desktop video player when primary video formats fail to resolve.
- **Home Chip Filters & Background Vocals (`[bg:]`):** Added Home feed chip filtering, `[bg:]` background vocal rows in LRC lyrics, clean timed-syllable parsing without word splitting, and playback-synced lyric strip marquee scrolling.
- **Remove Track from Playlist:** Remove tracks directly from both local and YouTube playlists via the row action button or context menu, indexed safely for duplicate songs.
- **Auto Re-Sync YouTube Account:** Automatically refreshes YouTube Music session cookies (preserving the selected brand channel), playlists, and liked tracks when reconnecting, periodically, on window focus, or on library auth errors — plus a toggle and manual **Re-sync now** control in **Account & integrations** and the account selector.
- **Include Lyrics in Lossless Downloads:** Automatically fetches and embeds synced lyrics when downloading lossless tracks (`FLAC`, `ALAC`, `WAV`) via `DesktopDownloadTagger`, with `<track>.lrc` sidecar fallback and cleanup on deletion, configurable in **Settings -> Downloads**.
- **Copy Log Playback Diagnostics:** Added a **Copy log** row in song menus (both row menus and the main player) that copies per-track resolution telemetry and YouTube `/player` refusal reasons (`PlayabilityLog`) with sensitive tokens and cookies automatically redacted.

### Improvements & Optimizations
- **Podcast Exclusion from Replay Charts:** Podcast tracks are excluded from Replay top songs, artists, albums, and play counts while retaining their listened duration totals.
- **Mirror Desktop Logs to Track Diagnostics:** Desktop audio engine, extension, and pre-cache log entries now mirror into the in-memory `TrackLog` buffer alongside playback traces for local and downloaded tracks.

### Bug Fixes
- **A-Z Scrollbar Header Clearance:** Jumping to a letter on **Downloads** or **Local Music** now clears floating sticky headers cleanly so the first matching song is never covered, and active-letter highlighting tracks the first row below the header.
- **Discord & Addon Connection Stability:** Keeps the shared OkHttp dispatcher executor alive when Ktor/Discord clients close (`ProcessLifetimeExecutor`) and moves addon connection pool eviction off the caller thread (`connectionEvictor`).

---

## [1.10.4] - 2026-12-15 (Hotfix for v1.10.3)

BitChord Desktop v1.10.4 is a targeted hotfix release built on **v1.10.3**. It keeps all v1.10.3 features intact while resolving missing cover art on Discord Rich Presence and stale repository cache behavior on Fedora.

### Bug Fixes
- **Discord Cover Art for Local, OpenSubsonic & YouTube Tracks:** Resolved missing album covers on Discord status cards by looking up public cover artwork cleanly via the iTunes Search API and falling back to reliable YouTube thumbnail URLs, while filtering out private LAN addresses, local file URIs, OpenSubsonic credential URLs, and out-of-order updates.
- **Immediate Fedora DNF Update Detection:** Updated the in-app Fedora upgrade command to include `--refresh` (`sudo dnf upgrade --refresh bitchord`) and added a 5-minute repository metadata cache expiry (`metadata_expire=5m`) so Fedora users see new releases right away instead of empty cache results.

---

## [1.10.3] - 2026-12-14

BitChord Desktop v1.10.3 brings your personal **OpenSubsonic** music servers directly into the app, introduces a brand-new **Turntable** player style, connects your **Discord** account with live audio quality details, adds smooth **scrollbars & A-Z quick-jump bars**, and delivers major sound quality and window fixes across Windows and Linux.

### What's New
- **Your Own Music Server (OpenSubsonic):** Connect Navidrome, Subsonic, or Airsonic servers in Sources & Extensions to browse your full library under **Library -> Subsonic**, search artists and albums, and see server picks on Home.
- **New Turntable Player Style:** Switch between the classic layout and a vinyl-inspired **Turntable** view for the main player, complete with size controls for the spinning disc, deck, and artist text.
- **Customize Glow & Expandable Settings:** Adjust **Ambient Art Glow** brightness independently for the main player and other pages, spot **Lossless / Hi-Res** badges right inside your queue, and unfold extra options cleanly inside nested Settings sections.
- **Improved Listen Together & Share Links:** Start or join a **Listen Together** room right from the main player's menu without closing the player screen, using the new `party.bitchord-desktop.my.id` and `share.bitchord-desktop.my.id` links that open straight into the desktop app.
- **Discord Account Sync & Audio Details:** Sign in to Discord inside **Account & integrations**, preview how your status card looks, and share live audio quality details (such as sample rate, bitrate, and Bit-Perfect mode) with friends.
- **Expanded Extensions, Addons & Source Switching:** Install and verify community extensions (including Bring-Your-Own extension support), switch music providers right from the search bar, pick your download source, and keep track of all downloads with a single queue button.
- **Detailed Song Info Page:** View full track credits, audio quality details, and release barcodes from the new **Song Detail** dialog.
- **Desktop Scrollbars & Quick A-Z Jump:** Navigate long playlists, albums, and libraries faster with native-feeling vertical scrollbars and an alphabetical **A-Z** jump bar on the side.
- **Automatic Offline Mode:** When your internet drops, BitChord Desktop smoothly switches to offline mode and hides online-only playlists so you can keep listening to local and downloaded tracks without interruption.

### Improvements & Optimizations
- **Smoother Streaming & Faster Track Starts:** Pre-loads more of the upcoming song to disk ahead of time, including lossless autoplay lookahead, so tracks start quickly and play steadily.
- **Clearer Cross-Platform Listen Together Tips:** Displays a helpful reminder inside Listen Together recommending YouTube Music songs when listening with friends on BitChord Mobile, since phones cannot always reach private servers or desktop extensions.
- **Polished Player & Menu Layout:** Moved the Turntable fullscreen volume slider closer to the deck, fixed bottom-bar popups so they always open upward cleanly, enabled quick audio status checks from the player badge, and tidied up Settings spacing.

### Bug Fixes
- **Linux Volume Controls & Multi-App Audio:** Fixed an issue when Bit-Perfect mode is off where laptop volume keys stopped working or blocked browser audio — normal Linux playback now shares sound smoothly while keeping exclusive DAC mode reliable.
- **Cleaner Audio & Fewer Crackles on Windows and Linux:** Improved audio buffering, added selectable Windows transfer modes and buffer sizes, and fixed occasional clicking or crackling noises during playback and USB DAC switching.
- **True Fullscreen on Windows:** Fixed `F11` and fullscreen mode so it properly covers the Windows taskbar and automatically hides the top window buttons.
- **Cleaner Frosted Glass & Dark Mode Contrast:** Removed a dark vertical seam along the right edge of the sidebar on Windows and sharpened text and button contrast over bright album covers in dark mode.
- **Clearer Download Messages & Addon Limits:** Replaced confusing download errors with clearer notices (including daily addon limit alerts) and made sure deleting local or downloaded songs cleans up cleanly.

---

## [1.10.2] - 2026-12-03

BitChord Desktop v1.10.2 introduces interactive **Replay '26** year-in-review stories, a redesigned capsule-style **Mini Compact Player** with selectable layouts, **Lite Automix** transitions, **Mobile Backup & Restore**, a refreshed **Local Music** page, built-in auto-updates, steadier volume for local tracks, and major playback reliability fixes across Windows and Linux.

### What's New
- **Replay '26 Stories & Poster Share:** Access your interactive **Replay '26** listening recap right from the `REPLAY'26` badge at the top of the sidebar, and save or share clean full-size recap posters from any story slide or Library -> Replay.
- **Redesigned Mini Compact Player & Layout Styles:** Enjoy a capsule-style floating Mini Player with circular album art, synced lyrics, shuffle and repeat controls, and a slide-out quick-action strip for liking songs, adding to playlists, copying links, and muting sound — plus a **Mini Player style** selector (**Default** and **Style 1**) in Appearance settings, and one-click Play to resume your last song when idle.
- **Lite Automix Mode:** Added a lighter Automix option for smoother transitions between songs while keeping CPU and memory usage low.
- **Mobile Backup & Restore:** Transfer and restore your library, playlists, listening history, and preferences seamlessly between BitChord Mobile and BitChord Desktop, with duplicate protection for Google Drive backups.
- **Redesigned Local Music & Downloads Page:** Cleaner frosted-glass header showing total duration and lossless track counts, sticky search and tab bar, **Quick Picks** cards at the top of your Songs tab, and quick format filters (**All formats**, **Lossless**, **Hi-Res Lossless**).
- **Built-In App Updates & Channel Choice:** Download updates in the background, verify file safety automatically, and update with one click (**Apply Update & Restart** on Linux AppImage and Windows). Stable and Pre-release feeds are kept strictly separate with a confirmation prompt, and Linux package manager users (`APT`, `DNF`, `Arch`) get a quick **Copy command** button.
- **Consistent Volume for Local Music:** Automatically balances loudness levels across local songs and albums (`Track`, `Album`, or `Off`) whenever Bit-Perfect mode is turned off.
- **Memory Profiles & Bit-Perfect Volume Mode:** Choose a memory preset that fits your PC (**Compact 384 MB**, **Balanced 512 MB**, **Low latency 768 MB ZGC**, or **High capacity 1024 MB**) with one-click cleanup, and switch anytime between **Fixed 100%** and **Hardware** volume control for supported external DACs.

### Improvements & Optimizations
- **Cleaner Sidebar & Navigation:** Placed the BitChord logo and `REPLAY'26` badge at the top of the sidebar, moved the collapse button to the bottom row, removed the manual Refresh button (clicking **Home** refreshes automatically), and unified page headers across screens.
- **Faster Startup & Lighter Idle Usage:** Optimized app startup, Automix analysis pacing, and background rendering so BitChord Desktop feels snappier and uses fewer system resources.
- **Polished Playback & Controls:** Improved bottom player bar spacing, startup dialogs, window-level keyboard shortcuts, and two-finger trackpad swipe-back gestures.

### Bug Fixes
- **Replay '26 Audio & Playback Resume on Windows:** Fixed silent music previews inside **Replay '26** stories on Windows and resolved an issue where closing Replay '26 could cause normal songs to skip continuously afterward.
- **Next-Track Audio & External DAC Reliability:** Fixed playback stalls when moving to the next song or using Bit-Perfect audio outputs, while preserving your hardware DAC volume when switching back to normal playback.
- **Automatic Stream Recovery:** Fixed an issue where failing online streams or long idle periods on Home could stall playback until restarting — BitChord now refreshes broken stream links automatically.
- **Live Streaming Stations:** Fixed playback for live streaming channels on the Home screen.
- **Replay '26 & Offline Artwork:** Fixed a crash when sharing Replay '26 stories, corrected poster logo sizing, and restored missing album artwork on offline downloads.
- **Mini Player & Media Widget Sync:** Fixed Mini Player button shaping and hide/close behavior, ensured volume, shuffle, and repeat controls apply immediately while minimized, and kept Linux/Windows media widgets and tray info synced when hidden.
- **Windows Updates & Memory Preset Persistence:** Fixed Windows installer updates not closing the running app cleanly and ensured **Balanced (`512 MB`)** and all other chosen Memory & GC presets stick reliably after restarting on Windows and Arch Linux.
- **Linux Wayland Window Sizing:** Fixed an issue on tiling Wayland desktops (such as `niri`, `sway`, and `hyprland`) where the window could render only in the top-left corner (`#12`, `#13`, thanks to `@everyoneexe`).

---

## [1.10.1] - 2026-11-29

BitChord Desktop v1.10.1 is now fully synced with upstream BitChord v1.10.1 and introduces over 20 new features, visual enhancements, audio tools, and reliability fixes — including Apple-style Liquid Glass and Light Mode, Music Video mode, Bit-Perfect audio, an Audio Spectrum Checker, Radio stations, Google Drive backups, official Linux package repositories, and an improved Windows installer.

### What's New
- **Liquid Glass Visuals:** Added Apple-inspired frosted Liquid Glass effects with a quick on/off toggle in Settings.
- **Light Mode & Theme Options:** Added full Light Mode alongside Dark Mode and automatic System theme matching.
- **Flat Ambient Glow:** Added an adaptive background glow colored smoothly to match your current album artwork.
- **Music Video Mode:** Switch directly between audio playback and music videos, with smart quality adjustment and auto-hidden lyrics while watching.
- **Bit-Perfect Audio:** Added Bit-Perfect playback mode so supported external audio devices receive clean, untouched sound.
- **Audio Spectrum Checker & Lossless Compare:** Visually inspect audio frequencies and compare Lossless vs. Hi-Res playback right inside the app.
- **Smart Audio Alignment:** Enjoy smoother beat matching and seamless transitions between songs.
- **Radio Stations:** Browse and listen to live Radio stations directly from BitChord Desktop.
- **Google Drive Backup & Restore:** Back up your library and settings manually or automatically to Google Drive with snapshot history and multi-device sync support.
- **Share Replay:** Create and share stylized Replay listening recap cards.
- **Performance Mode:** Added a High Performance mode for smoother scrolling and steadier pacing on high-refresh-rate displays.
- **Animation & Blend Controls:** Added dedicated toggles to reduce animations and turn off color blending effects.
- **Hide Player Lyrics Preview:** Added a button in the main player to quickly hide or show lyrics while listening.
- **Two-Finger Back Gesture Toggle:** Added a toggle in Settings to enable or disable the two-finger swipe-right back gesture.
- **Official Linux Repositories & Arch Package:** Install and auto-update BitChord through `APT` (Debian/Ubuntu), `DNF` (Fedora/RHEL), `AUR` (`paru`/`yay`), or standalone Arch packages.

### Improvements & Optimizations
- **Redesigned Settings Menu:** Reorganized Settings into clean, mobile-inspired categories so options are faster to find.
- **Refreshed Local Music Experience:** Cleaner Local Music layout with dedicated local playlists and folder browsing.
- **Smoother Motion & Animations:** Polished transition curves and reduced visual stutter across playback, navigation, and popups.
- **Flexible Windows Setup Installer:** Added support for choosing a custom installation folder and cleanly replacing older versions during updates.
- **Synced with Upstream BitChord v1.10.1:** Fully synchronized with upstream BitChord v1.10.1, updating core playback stability, in-app base sync version info, and lyrics sources (LRCLIB, BetterLyrics, KuGou, YouTube Captions).
- **Refreshed Web Portal:** Added automatic latest stable changelog display, Linux distro install guides, and a new browser tab icon on the website.

### Bug Fixes
- **Single Window Launch:** Fixed a bug where launching the app again could open multiple duplicate windows instead of bringing back the active window.
- **Clean App Updates:** Fixed issues where updating BitChord on Windows and Linux failed to cleanly overwrite the previous installation.
- **Local Music Cover Art:** Fixed missing album cover artwork when playing tracks from your local music folder.
- **Local Artist & Album Detection:** Fixed inconsistent artist and album grouping in the Local Music library.
- **Listen Together & Privacy Reliability:** Fixed reconnection reliability in Listen Together rooms and ensured personal tokens are never written to app logs.

---

## [1.10.0] - 2026-11-24

BitChord Desktop v1.10.0 is a major milestone release that synchronizes with upstream BitChord 1.10, introduces a redesigned Listen Together party system with zero-setup Quick Party mode, animated artist banners, Best Part scrubber highlights, and enhanced playlist management alongside significant stability and performance optimizations.

### What's New & Highlights

#### Upstream BitChord 1.10 Synchronization
- **AutoMix & Canvas Transitions**: Seamless track blending with organic artwork transitions, Spotify Canvas handling, mixing badges, and nested settings controls.
- **Enhanced Queue & Playlists**: Queue multi-select mode with bulk playlist actions, swipe gestures, undo snackbars, and automatic upcoming songs view.
- **Timed Lyrics Synchronization**: Real-time line and syllable synchronization from YouTube Music, LRCLIB, and Musixmatch with extended glow feathering.
- **Library & Download Improvements**: Isolated artwork per local audio track, auto-download for liked tracks, and audio fade-out for sleep timers.

#### Listen Together & Party Mode Overhaul
- **Zero-Setup Quick Party**: Instant one-click party room creation and joining powered by a dedicated high-performance VPS (`party.bitchord.my.id`), eliminating manual server configuration.
- **Custom Party & Cloudflare Quick Tunnel**: Flexible support for self-hosted VPS and local one-click `cloudflared` tunnel hosting without port forwarding.
- **Integrated Server Distribution**: Bundled `party-server` binaries into Linux AppImage and Windows distributions with automated local loopback resolution.

#### Interface, Visuals & Desktop Polish
- **Animated Artist Banners**: High-definition HLS video banners for artist profile headers with user opt-in toggle in settings.
- **Best Part Scrubber Highlights**: Visual markers for popular song segments directly integrated into the liquid glass scrubber timeline.
- **AutoMix Artwork Controls**: Fine-grained settings for mini-player art transitions and background canvas blending.
- **Desktop Branding**: Unified all application surfaces with clean BitChord Desktop identifiers.
- **System Tray Polish**: Refined tray menu typography and clean system labels without legacy icon glyphs.

#### Playlist Management & Desktop Controls
- **Full Playlist Actions**: Direct renaming, deletion, and editing for both local and account playlists from the sidebar context menu.
- **Shortcut Protection**: Keyboard shortcuts now gracefully yield during active search field text input to prevent accidental playback triggering.

#### Performance, Packaging & Infrastructure
- **Universal Linux AppImage Task**: Added native `:desktopApp:packageAppImage` Gradle build task.
- **Windows Blur Stability**: Pinned Windows Haze dependency to 1.7.3 to prevent runtime `NoSuchMethodError` crashes.
- **Memory & CPU Optimizations**: Reduced fullscreen lyrics rendering overhead and background resource footprint.
- **Static Landing Portal**: Launched official GitHub Pages portal with liquid glass styling, ambient running glow, language selector (EN/ID), and live release download tracking.

---

## [1.9.2] - 2026-11-20

BitChord Desktop v1.9.2 is a major stable release bringing a refined Apple Music-inspired player experience, native Listen Together party hosting via Cloudflare Quick Tunnel, comprehensive liquid-glass visual enhancements, and full multi-language localization.

### What's New & Highlights

#### Apple Music-Inspired Player Bar & Navigation
- **Interactive Blurred Scrubber**: Refined bottom bar timeline with hover-activated time display, soft frosted blur backdrop, and precise seek scrubbing.
- **Auto-Scrolling Marquee**: Smooth horizontal marquee scroll for overflowing song titles and artist/album credits when the window is compact.
- **Multi-Artist & Album Jump**: Independent clickable links for each artist on multi-artist tracks, plus direct jump to the active album.
- **Dynamic Play/Pause Synchronization**: Collection headers (Albums, Playlists) and Artist view play buttons now accurately reflect active playback status with instant toggle.
- **Maximized Player Polish**: Restored full shuffle, repeat, and queue controls with smooth backdrop haze sampling.

#### Listen Together & Cloudflare Quick Tunnel
- **Instant Public Party Hosting**: Integrated Cloudflare Quick Tunnel (`trycloudflare.com`) allows hosting local party rooms without manual port forwarding or static IPs.
- **System Checker**: In-app detection of the `cloudflared` CLI with one-click installation copy commands for Windows (PowerShell/CMD) and Linux (Terminal).
- **Server Telemetry**: Real-time status reporting and latency monitoring for both built-in and custom party servers.

#### Interface Polish & Liquid Frosted Glass
- **Elevated Liquid Glass**: Consistent frosted-glass blur with specular highlights across lyrics, queue side panels, song context menus, and tooltips.
- **Smart Search Input**: Instant clear button (`x`) in the sidebar search field to quickly reset search queries.
- **Sidebar & Rail Mode**: Improved back-navigation, inward dropdown positioning, and sidebar rail mode tooltips.

#### System, Localization & Infrastructure
- **Dynamic OS Detection**: Added Windows 11 build detection via NT kernel build queries, avoiding legacy fallback to Windows 10.
- **Multi-Language Localization**: Full dynamic internationalization support (English and Indonesian) across all new features, error dialogs, system diagnostics, and uninstaller hints.
- **Brand & Documentation Refresh**: Unified project branding as **BitChord Desktop**, updated documentation ([DESKTOP.md](DESKTOP.md), [CONTRIBUTING.md](CONTRIBUTING.md)), and established an isolated `assets` branch for media files to keep repository clone sizes ultra-lightweight.

---

For detailed installation guides and shortcuts, visit the [BitChord Desktop Guide](DESKTOP.md).
