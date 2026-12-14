# Changelog

All notable changes to **BitChord Desktop** will be documented in this file.

---

## [1.10.3] - 2026-12-14

BitChord Desktop v1.10.3 introduces native **OpenSubsonic** library and streaming integration, a selectable **Turntable** main player layout, **Discord Account & Rich Presence** with live audio telemetry, **Vertical Scrollbars & A-Z Quick-Jump Scrubber**, expandable nested Settings, **Song Detail** metadata inspection, custom share/party domain routing, and major audio & windowing reliability fixes across Linux and Windows.

### What's New
- **Native OpenSubsonic Integration:** Add OpenSubsonic servers in Sources & Extensions, browse synced server libraries under **Library -> Subsonic**, search tracks, albums, and artists, and explore OpenSubsonic shelves on Home.
- **Turntable Main Player & Appearance Controls:** Added a **Turntable** Main Player style alongside the Default layout, independent Ambient Art Glow intensity controls for the player and main views, lossless/Hi-Res queue badges, collapsible nested Settings branches, and enforced audio-only playback rules when switching to video is disabled in Turntable mode.
- **Listen Together Overlay & Cross-Platform Guidance:** Accessible directly from the Main Player option menu as an overlay without closing the player, with clear guidance recommending YouTube Music tracks for optimal cross-platform sync with BitChord Mobile.
- **Discord Rich Presence & Account Sync:** Link your Discord account in **Account & integrations** with a live presence card preview showing sample rate, bitrate, and Bit-Perfect output status.
- **Vertical Scrollbars & Alphabetical Scrubber:** Added desktop vertical scrollbars across scrollable pages and an interactive A-Z quick-jump scrubber for alphabetized lists.
- **Extensions, Metadata & Offline Resilience:** Integrated **Mornye** extensions via an expanded Rust runtime with verification prompts and provider switching, BYO extensions & download platform picker, **Song Detail** metadata/barcode inspection, deeper disk pre-caching with 35s remote decode-ahead, and automatic offline navigation fallback when disconnected.
- **Dedicated Party & Share Links:** Migrated Listen Together (`party.bitchord-desktop.my.id`) and share links (`share.bitchord-desktop.my.id`) with `bitchord://` deep-link routing.

### Improvements & Fixes
- **Linux PipeWire Shared Playback & D-Bus Handoff:** Routed Linux shared-mode audio (`Bit-Perfect` off) natively through PipeWire/PulseAudio (`libpulse.so.0`) without seizing D-Bus `ReserveDevice1`, restoring OS volume/mute control, simultaneous browser playback, and cleaner ALSA Direct D-Bus handoffs.
- **Windows Audio Buffer & WASAPI Stability:** Added configurable buffer sizing, Event-Driven vs. Push WASAPI mode options, packet-aligned exclusive priming, and improved USB DAC detection.
- **True Windows Fullscreen & Liquid Glass Polish:** Fixed `F11`/fullscreen to cover the Windows taskbar and auto-hide caption controls, removed right-edge sidebar shadow seams over Mica backdrops, and sharpened dark-mode contrast over bright ambient covers.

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
