<div align="center">

<img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/Banner.png" alt="BitChord Desktop Banner" width="100%" />

<br/><br/>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/Logo.png">
  <source media="(prefers-color-scheme: light)" srcset="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/Logo-Light.png">
  <img alt="BitChord Desktop" src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/Logo.png" width="320">
</picture>

### Aesthetic, High-Performance YouTube Music Client for Linux & Windows

<p align="center">
  <a href="https://github.com/efzynx/BitChord-Desktop/releases"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/badge-release.svg" alt="Release v1.11.12" height="30" /></a>
  &nbsp;
  <a href="#download"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/badge-platform.svg" alt="Linux &amp; Windows" height="30" /></a>
  &nbsp;
  <a href="https://www.jetbrains.com/lp/compose-multiplatform/"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/badge-framework.svg" alt="Compose Multiplatform" height="30" /></a>
  &nbsp;
  <a href="#desktop-architecture--native-integrations"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/badge-audio.svg" alt="FFmpeg 7.1 Hi-Res" height="30" /></a>
  &nbsp;
  <a href="https://github.com/efzynx/BitChord-Desktop/releases"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/badge-downloads.svg" alt="Total Downloads" height="30" /></a>
  &nbsp;
  <a href="LICENSE"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/badge-license.svg" alt="GPL-3.0 License" height="30" /></a>
</p>

<br/>

[**Download**](#download) &bull; [**Screenshots**](#screenshots) &bull; [**Key Features**](#key-features) &bull; [**Listen Together**](#listen-together-party-mode) &bull; [**Native Integrations**](#desktop-architecture--native-integrations) &bull; [**Shortcuts**](#keyboard-shortcuts) &bull; [**Desktop Guide**](DESKTOP.md) &bull; [**Contributing**](#contributing)

</div>

> [!IMPORTANT]
> BitChord Desktop is an independent open-source audio client and is not affiliated with, endorsed by, or connected to YouTube, Google, or any of their parent companies.

---

## About This Project

BitChord Desktop is an independent, community-driven desktop port of BitChord by Kushagra Singh.

Originally initiated by [Kushagra Singh](https://github.com/kushagrasinghx) as an Android application (BitChord), earlier desktop prototypes were discontinued in the upstream repository.

**This project ([efzynx/BitChord-Desktop](https://github.com/efzynx/BitChord-Desktop)) is an active, dedicated continuation that reconstructs, modernizes, and maintains high-performance native desktop clients for Linux and Windows.**

Built on **Compose Multiplatform (Jetpack Compose on Desktop JVM)** and an integrated **C++ / JavaCPP FFmpeg 7.1 audio pipeline**, BitChord Desktop delivers a refined frosted-glass interface, ultra low-latency playback, native OS media integrations, word-by-word synced lyrics, and real-time Listen Together room synchronization.

The architectural reconstruction, desktop porting, C++/FFmpeg optimizations, bug fixes, and feature expansions in this repository are actively developed and maintained by [@efzynx](https://github.com/efzynx) with full engineering assistance from **Google DeepMind Gemini** (via the Antigravity agent system).

---

## Screenshots

<details open>
<summary><b>Click to expand / collapse application screenshots</b></summary>
<br/>

<table width="100%">
  <tr>
    <td width="50%" align="center"><b>Home & Player Bar</b><br/><br/><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/screenshots/bitchord-home.webp" alt="Home Screen" width="100%" /></td>
    <td width="50%" align="center"><b>Synced Lyrics (Apple Music Style)</b><br/><br/><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/screenshots/bitchord-home-with-lyric.webp" alt="Home with Synced Lyrics" width="100%" /></td>
  </tr>
  <tr>
    <td width="50%" align="center"><b>Explore & Recommendations</b><br/><br/><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/screenshots/bitchord-explore.webp" alt="Explore Screen" width="100%" /></td>
    <td width="50%" align="center"><b>Playlist & Collection View</b><br/><br/><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/screenshots/bitchord-playlist.webp" alt="Playlist Screen" width="100%" /></td>
  </tr>
  <tr>
    <td width="50%" align="center"><b>Local Music Library</b><br/><br/><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/screenshots/bitchord-library.webp" alt="Library Screen" width="100%" /></td>
    <td width="50%" align="center"><b>Maximized Player & Backdrop</b><br/><br/><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/screenshots/bitchord-max-player.webp" alt="Maximized Player Screen" width="100%" /></td>
  </tr>
</table>

</details>

---

## Key Features

<table>
  <tr>
    <td width="50%" valign="top">

### Aesthetic Interface & Experience
- **Apple Music-Style & Turntable Main Players**: Switch between the classic Apple Music-inspired player bar and the selectable **Turntable** layout, with Liquid Glass chrome and an interactive blurred progress scrub on hover.
- **Dynamic Color Palette & Ambient Art Glow**: Real-time Material color extraction directly from album artwork with independent glow intensity sliders for the player and main views.
- **Winter & Christmas Edition Themes**: Selectable `Auto` (active December–February), `Winter`, `Christmas`, or `Off` seasonal editions featuring static frosted-glass SkSL shaders, configurable snowfall (`Off` / `Light` / `Medium` / `Heavy`), vector Christmas tree & fairy-light garlands, sidebar ornaments, and per-theme intensity/area sliders across **Default** and **Turntable** players.
- **Smart Overflow Marquee & Quick Navigation**: Auto-scrolling horizontal marquee for titles/credits in compact windows, synced lyric strip marquee, desktop vertical scrollbars, and a header-aware A-Z quick-jump scrubber.
- **Multi-Artist & Album Navigation**: Clickable multi-artist credits and direct album jump buttons from the player bar.
- **Synchronized Syllable Lyrics & Background Vocals**: Frame-rate accurate word-by-word animated lyrics with `[bg:]` background vocal support (powered by LRCLIB, BetterLyrics, YouTube Captions, KuGou, and local embedded tags), plus automatic lyric embedding or `.lrc` sidecar export for lossless downloads (`FLAC`, `ALAC`, `WAV`).
- **Animated Album Canvas & Replay '26**: Spotify Canvas motion artwork support alongside interactive Replay '26 recap stories (excluding podcasts from music charts while keeping total listening minutes) and poster exports.
- **Playlist Management**: Direct track removal from both local and YouTube playlists via inline row controls and right-click context menus.
- **Responsive Layout**: Seamless transition between wide-screen desktop mode, compact floating Mini Player styles, and true taskbar-covering fullscreen.

### Social & Collaborative Listening
<a id="listen-together-party-mode"></a>
- **Listen Together (Party Mode)**: Real-time room synchronization (`party.bitchord-desktop.my.id`) accessible as an overlay inside the Main Player, with `share.bitchord-desktop.my.id` and `bitchord://` deep links.
- **Cloudflare Quick Tunnel**: One-click public tunneling via `trycloudflare.com` to host party rooms without opening router ports or configuring static IPs.
- **Multi-Language Support**: Localization system supporting 16 languages across desktop UI catalogues.

    </td>
    <td width="50%" valign="top">

### High-Fidelity Audio Engine
- **Native FFmpeg 7.1 Pipeline**: JavaCPP decoding supporting Lossless Hi-Res (FLAC, ALAC, WAV) and web formats (Opus, AAC, MP3, WebM), paired with native **OpenSubsonic** server streaming & library browsing.
- **Linux PipeWire & Windows WASAPI Reliability**: Native PipeWire/PulseAudio shared-mode routing on Linux (`libpulse.so.0`), configurable Windows WASAPI buffer/transfer modes (`Push` / `Event-Driven`), and exclusive USB **Bit-Perfect DAC** output.
- **Windowed Range Streaming & Pre-Cache**: Eliminates throttling using chunked byte-range requests with disk caching and 35s remote decode-ahead.
- **Audio Spectrum & ReplayGain**: Built-in spectrogram/bit-depth verification, Song Detail metadata inspection, and Track/Album loudness normalization.
- **Gapless, Crossfade & DJ Automix**: Smooth 0-12 second transitions plus beat-matched Lite/Standard Automix.

### System & Connectivity
- **Native Discord RPC & Account Sync**: Local IPC via Unix Domain Sockets (Linux) and Named Pipes (Windows), plus in-app Discord account linking and live presence telemetry (sample rate, bitrate, Bit-Perfect status).
- **Rust Extension Runtime & Audio Scrobbling**: Sandboxed Rust runtime (`desktopApp/native/extensions`) supporting Mornye/BYO extensions alongside Last.fm and ListenBrainz tracking.
- **Resilient Streaming & Per-Network IPv4 Fallback**: Powered by `InnerTubeX 0.14.0` with parallel hedged stream starts, signed-in `WEB_REMIX` prioritization, video fallback sources (`visionOS` / `NewPipe`), and automatic per-network IPv4 fallback memory.
- **Local Library, Auto-Synced Accounts & Backups**: Real-time folder watching (`~/Music`, `~/Downloads`), offline downloads with optional lossless lyric embedding, automatic YouTube account session re-sync, and Google Drive / mobile backup restore.
- **In-App Updater & Track Diagnostics**: Automatic SHA-256 verified updates on Linux AppImage, Windows EXE/MSI/ZIP, and `APT`/`DNF`/`AUR` commands, built-in system diagnostics, and one-click **Copy log** playback diagnostics with automatic secret redaction.

    </td>
  </tr>
</table>

---
## Desktop Architecture & Native Integrations

### Linux Platform Integration
- **MPRIS D-Bus Specification**: Native integration with `org.mpris.MediaPlayer2` and `org.mpris.MediaPlayer2.Player`. Fully compatible with GNOME Media, KDE Plasma Media Player, `playerctl`, and lock screens.
- **Hardware Multimedia Keys**: Global media key listeners for Play, Pause, Next, Previous, and Stop.
- **FreeDesktop Standards**: Compliant `.desktop` launcher with context menu actions (Play/Pause, Next, Previous) and high-resolution vector icons.
- **Production Packaging**: Universal **AppImage**, Debian/Ubuntu **DEB**, Fedora/RHEL **RPM**, Arch Linux **pkg.tar.zst**, official **APT / DNF / AUR** repositories, and standalone portable tarballs.
- **One-Command User Installer**: Automated script via `scripts/install-desktop.sh` registering icons and launchers to `~/.local`.

### Windows Platform Integration
- **System Media Transport Controls (SMTC)**: Native Windows media transport controls displayed in the volume overlay, taskbar thumbnail, and lock screen.
- **Native Installers**: Automated builds for Windows Installer (**MSI**) and setup executable (**EXE**).
- **Portable Distribution**: Clean portable `.zip` featuring a silent runner (`BitChord.vbs`) that executes the player in the background without terminal prompts.

### Discord Rich Presence (RPC)
- Direct local Inter-Process Communication (IPC) via **Unix Domain Sockets** on Linux and **Named Pipes** on Windows.
- Eliminates third-party bots, account tokens, or login credentials. Automatically publishes playing status, album art, elapsed time, and metadata.

---

## Download

Install BitChord Desktop directly through your Linux distribution's package manager or download the Windows installer from [**GitHub Releases**](https://github.com/efzynx/BitChord-Desktop/releases) and the [**Official Web Portal**](https://bitchord-desktop.my.id/).

### Linux — Official Package Repositories (Recommended)

Use your distribution's native package manager (`https://pkg-bitchord.efzyn.my.id`) so BitChord Desktop installs with signed packages and receives automatic updates:

- **Debian / Ubuntu / Linux Mint / Pop!_OS (`apt`)**:
  ```bash
  curl -fsSL https://pkg-bitchord.efzyn.my.id/KEY.gpg | sudo gpg --dearmor -o /usr/share/keyrings/bitchord-desktop.gpg
  echo "deb [arch=amd64 signed-by=/usr/share/keyrings/bitchord-desktop.gpg] https://pkg-bitchord.efzyn.my.id stable main" | sudo tee /etc/apt/sources.list.d/bitchord-desktop.list
  sudo apt update && sudo apt install bitchord
  ```
- **Fedora / RHEL / openSUSE (`dnf`)**:
  ```bash
  sudo curl -fsSL https://pkg-bitchord.efzyn.my.id/bitchord.repo -o /etc/yum.repos.d/bitchord-desktop.repo
  sudo dnf install bitchord
  ```
- **Arch Linux / CachyOS / EndeavourOS / Manjaro (`paru` / `yay`)**:
  ```bash
  paru -S bitchord-desktop-bin
  # or: yay -S bitchord-desktop-bin
  ```

### Windows & Portable Downloads

| Platform | Package Format | Direct Download (Latest Stable) | Description |
| :--- | :--- | :--- | :--- |
| **Windows** | **Setup EXE** | [**Download .exe**](https://github.com/efzynx/BitChord-Desktop/releases/download/v1.11.12/BitChord-1.11.12.exe) | **Recommended**. Windows Setup installer with custom path support, Start Menu, and Desktop shortcuts. |
| **Windows** | **MSI** | [**Download .msi**](https://github.com/efzynx/BitChord-Desktop/releases/download/v1.11.12/BitChord-1.11.12.msi) | Standard Windows Installer package for system-wide deployment. |
| **Windows** | **ZIP (Portable)** | [**Download .zip**](https://github.com/efzynx/BitChord-Desktop/releases/download/v1.11.12/BitChord-1.11.12-windows-portable.zip) | Standalone portable archive with silent background runner (`BitChord.vbs`). |
| **Linux** | **AppImage** | [**Download .AppImage**](https://github.com/efzynx/BitChord-Desktop/releases/download/v1.11.12/BitChord-1.11.12-x86_64.AppImage) | Universal portable Linux executable (no repository setup required). |
| **Linux** | **Tar.gz** | [**Download .tar.gz**](https://github.com/efzynx/BitChord-Desktop/releases/download/v1.11.12/BitChord-1.11.12-linux-x64.tar.gz) | Portable archive with automated `install-desktop.sh` launcher script. |

> [!TIP]
> Visit the [**BitChord Web Portal**](https://bitchord-desktop.my.id/) for distro-specific copy commands and one-click downloads, or [**DESKTOP.md**](DESKTOP.md) for offline/manual fallback packages (`.deb`, `.rpm`, `.pkg.tar.zst`) and uninstallation steps.

---

## Keyboard Shortcuts

| Shortcut | Action |
| :--- | :--- |
| **`Space`** | Play / Pause |
| **`Media Play/Pause`** | Hardware multimedia toggle |
| **`Media Next / Prev`** | Next track / Previous track |
| **`Left Arrow` (`<-`)** | Seek backward 5 seconds |
| **`Right Arrow` (`->`)** | Seek forward 5 seconds |
| **`Up Arrow` (`^`)** | Volume up (+5%) |
| **`Down Arrow` (`v`)** | Volume down (-5%) |
| **`M`** | Mute / Unmute |
| **`Ctrl + F` / `Cmd + F`** | Focus search input field |
| **`Ctrl + ,` / `Cmd + ,`** | Open Settings & System Info dashboard |
| **`F11` / `F`** | Toggle Fullscreen mode |
| **`Esc`** | Dismiss Now Playing / Dialogs / Return to previous view |

---

## Building from Source

### Prerequisites
- **JDK 17** or higher
- **Rust toolchain (`cargo` / `rustc`)** for the native extension bridge under `desktopApp/native/extensions` (plus `libclang-dev` on Linux)
- Git

### Build & Run
```bash
# Clone the repository
git clone https://github.com/efzynx/BitChord-Desktop.git
cd BitChord-Desktop

# Run the desktop application locally
./gradlew :desktopApp:run

# Package a universal Linux AppImage
./gradlew :desktopApp:packageAppImage

# Package a Windows portable distribution (on Windows)
gradlew.bat :desktopApp:windowsPortable -Pbitchord.target=windows
```

---

## Contributing

Contributions are warmly welcomed! Please read our [Contributing Guide](CONTRIBUTING.md) and [Code of Conduct](CODE_OF_CONDUCT.md) prior to submitting pull requests.

[**Contributing Guide**](CONTRIBUTING.md) &bull; [**Code of Conduct**](CODE_OF_CONDUCT.md) &bull; [**Maintainers**](MAINTAINERS.md) &bull; [**Desktop Docs**](DESKTOP.md) &bull; [**Additional Docs**](ADDITIONAL.md)

### Contributors

Thanks to everyone contributing code, bug reports, and ideas to **BitChord Desktop**. The top 20 contributors are shown below and update automatically whenever pull requests or issues are created or updated.

<!-- CONTRIBUTORS:START -->
<p align="center">
  <a href="https://github.com/efzynx"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/contributors/efzynx.svg?v=a5fd673f" alt="efzynx - Maintainer" height="52" /></a>
  &nbsp;
  <a href="https://github.com/everyoneexe"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/contributors/everyoneexe.svg?v=56b931fa" alt="everyoneexe - Code · Issues" height="52" /></a>
  &nbsp;
  <a href="https://github.com/Dhisaan"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/contributors/Dhisaan.svg?v=5e5c5255" alt="Dhisaan - Issues" height="52" /></a>
  &nbsp;
  <a href="https://github.com/holymoly99-ui"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/contributors/holymoly99-ui.svg?v=dd5118b8" alt="holymoly99-ui - Issues" height="52" /></a>
  &nbsp;
  <a href="https://github.com/MeNavel"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/contributors/MeNavel.svg?v=6608b4de" alt="MeNavel - Issues" height="52" /></a>
</p>
<!-- CONTRIBUTORS:END -->

### Credits & Acknowledgements
- **Original BitChord Author**: [Kushagra Singh](https://github.com/kushagrasinghx) ([kushagrasinghx/BitChord](https://github.com/kushagrasinghx/BitChord))
- **Desktop Port & Maintenance**: [efzynx](https://github.com/efzynx) ([efzynx/BitChord-Desktop](https://github.com/efzynx/BitChord-Desktop))
- **AI Engineering Partner**: [Google DeepMind Gemini](https://deepmind.google/technologies/gemini/) (via Google Antigravity Agent System)
- **Apple Music Lyrics Engine**: [binimum](https://github.com/binimum/am-lyrics)
- **Bit-Perfect DAC Passthrough**: [Mornye](https://github.com/mornyeapp/Mornye)
- Community contributors across upstream and desktop repositories.

---

## Support

BitChord Desktop is free and open-source software. If you enjoy using BitChord Desktop and want to support its ongoing development and maintenance:

<p align="center">
  <a href="https://ko-fi.com/efzynx" target="_blank" rel="noopener noreferrer"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/support-kofi.svg" alt="Support on Ko-fi" height="42" /></a>
  &nbsp;&nbsp;
  <a href="https://trakteer.id/efzyn/gift" target="_blank" rel="noopener noreferrer"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/support-trakteer.svg" alt="Support on Trakteer" height="42" /></a>
  &nbsp;&nbsp;
  <a href="https://saweria.co/efzynx" target="_blank" rel="noopener noreferrer"><img src="https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets/badges/support-saweria.svg" alt="Support on Saweria" height="42" /></a>
</p>

---

## Disclaimer & Legal Notice

BitChord Desktop is an independent, community-driven desktop port of BitChord by Kushagra Singh. It is not affiliated with, endorsed by, or associated with Google LLC, YouTube, Deezer, or Telegram.

- **No Media Hosting**: BitChord Desktop does not host, upload, or store copyrighted audio content. It functions as an interface to index local storage or stream via public-facing APIs.
- **Fair Use**: This project is developed for educational and personal research purposes. Users are responsible for ensuring compliance with applicable regional laws and third-party terms of service.
- **License**: Distributed under the **GNU General Public License v3.0 (GPLv3)**. See [LICENSE](LICENSE) for details.

---

<div align="center">

&copy; 2026 BitChord Desktop Contributors. Licensed under GPL-3.0.

</div>
