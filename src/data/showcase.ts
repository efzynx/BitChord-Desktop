export type Locale = 'en' | 'id'

export interface StageScreen {
  id: string
  indexLabel: string
  navLabel: Record<Locale, string>
  title: Record<Locale, string>
  description: Record<Locale, string>
  anchorTagline: Record<Locale, string>
  metricPrimary: string
  metricSecondary: Record<Locale, string>
  glowColor: string
  image: string
  imageAlt: Record<Locale, string>
}

export interface LinuxDistroSpec {
  id: 'apt' | 'dnf' | 'aur' | 'portable'
  label: string
  title: string
  command?: string
}

export interface StoryBeat {
  id: 'runtime' | 'audio' | 'origins'
  indexLabel: string
  navLabel: Record<Locale, string>
  title: Record<Locale, string>
  description: Record<Locale, string>
  metricPrimary: string
  metricSecondary: Record<Locale, string>
  glowColor: string
  specs: Array<{
    label: Record<Locale, string>
    value: string
  }>
}

export interface CommunityCardSpec {
  id: 'discord' | 'kofi' | 'trakteer' | 'github'
  title: string
  url: string
  handle: string
  frontHint: Record<Locale, string>
  backHint: Record<Locale, string>
  actionLabel: Record<Locale, string>
  glowColor: string
  accentText: string
}

export const ASSETS_BASE = 'https://raw.githubusercontent.com/efzynx/BitChord-Desktop/assets'
export const DISCORD_INVITE_URL = 'https://discord.gg/wfwCUnfjdz'
export const KOFI_URL = 'https://ko-fi.com/efzynx'
export const TRAKTEER_URL = 'https://trakteer.id/efzyn/gift'
export const REPO_SLUG = 'efzynx/BitChord-Desktop'
export const FALLBACK_VERSION = 'v1.11.12'

export const SHOWCASE_STAGES: StageScreen[] = [
  {
    id: 'main-player',
    indexLabel: '1',
    navLabel: { en: 'Main Player', id: 'Pemutar Utama' },
    title: {
      en: 'Centered around\nyour album art.',
      id: 'Berpusat pada\nsampul album.',
    },
    description: {
      en: 'Full-window playback shaped around cover art, with adaptive background glow, quick queue access, and system media controls.',
      id: 'Tampilan pemutar penuh yang menonjolkan sampul album, pendar warna latar adaptif, antrean inline, dan kontrol media bawaan sistem.',
    },
    anchorTagline: {
      en: 'Full-window desktop player\nfor Linux and Windows.',
      id: 'Pemutar desktop penuh\nuntuk Linux dan Windows.',
    },
    metricPrimary: 'Skiko',
    metricSecondary: {
      en: 'GPU-rendered desktop UI',
      id: 'Antarmuka akselerasi GPU',
    },
    glowColor: 'rgba(255, 45, 85, 0.25)',
    image: `${ASSETS_BASE}/screenshots/bitchord-max-player.webp`,
    imageAlt: {
      en: 'BitChord Desktop default main player screen with centered album art and playback controls',
      id: 'Layar pemutar utama bawaan BitChord Desktop dengan sampul album terpusat dan kontrol pemutaran',
    },
  },
  {
    id: 'turntable',
    indexLabel: '2',
    navLabel: { en: 'Turntable', id: 'Turntable' },
    title: {
      en: 'Spinning vinyl\nand word lyrics.',
      id: 'Piringan vinyl\ndan lirik kata.',
    },
    description: {
      en: 'Switch the player to a turntable layout with adjustable disc size and typography, synchronized word-by-word and [bg:] lyrics, and queue format badges.',
      id: 'Ubah tampilan ke mode turntable dengan ukuran piringan yang bisa diatur, lirik per kata beserta vokal latar [bg:], serta penanda kualitas lagu di antrean.',
    },
    anchorTagline: {
      en: 'Word-timed lyrics\nbeside the spinning disc.',
      id: 'Lirik sinkron per kata\ndi sisi piringan vinyl.',
    },
    metricPrimary: 'LRCLIB',
    metricSecondary: {
      en: 'Word-by-word lyric sync',
      id: 'Lirik tersinkron per kata',
    },
    glowColor: 'rgba(255, 58, 92, 0.24)',
    image: `${ASSETS_BASE}/screenshots/showcase-turntable-lyrics.webp`,
    imageAlt: {
      en: 'BitChord Desktop Turntable view showing spinning vinyl artwork and word-synchronized lyrics',
      id: 'Tampilan Turntable BitChord Desktop dengan piringan vinyl dan lirik tersinkron per kata',
    },
  },
  {
    id: 'audio-pipeline',
    indexLabel: '3',
    navLabel: { en: 'Audio Engine', id: 'Mesin Audio' },
    title: {
      en: 'Direct audio\nto your DAC.',
      id: 'Jalur audio\nlangsung ke DAC.',
    },
    description: {
      en: 'Decode FLAC, ALAC, and WAV through FFmpeg 7.1 at 32-bit float precision, then route output over PipeWire or WASAPI with configurable buffering and Bit-Perfect mode.',
      id: 'Dekode FLAC, ALAC, dan WAV lewat FFmpeg 7.1 pada presisi 32-bit float, lalu kirim langsung melalui PipeWire atau WASAPI dengan pengaturan buffer dan mode Bit-Perfect.',
    },
    anchorTagline: {
      en: 'Direct PipeWire and\nWASAPI device control.',
      id: 'Kendali langsung output\nPipeWire dan WASAPI.',
    },
    metricPrimary: '32-bit',
    metricSecondary: {
      en: 'FFmpeg 7.1 + Direct DAC',
      id: 'FFmpeg 7.1 + DAC Langsung',
    },
    glowColor: 'rgba(218, 42, 118, 0.26)',
    image: `${ASSETS_BASE}/screenshots/showcase-audio-bitperfect.webp`,
    imageAlt: {
      en: 'BitChord Desktop playback settings showing Bit-Perfect output, WASAPI mode, and audio buffer size slider',
      id: 'Pengaturan pemutaran BitChord Desktop menampilkan output Bit-Perfect, mode WASAPI, dan slider buffer audio',
    },
  },
  {
    id: 'opensubsonic',
    indexLabel: '4',
    navLabel: { en: 'OpenSubsonic', id: 'OpenSubsonic' },
    title: {
      en: 'Your server\ninside Library.',
      id: 'Server pribadi\ndi satu pustaka.',
    },
    description: {
      en: 'Connect Navidrome, Subsonic, or Airsonic servers in Sources and Extensions to browse albums, artists, and search results alongside online streams.',
      id: 'Hubungkan server Navidrome, Subsonic, atau Airsonic di Sources & Extensions untuk menelusuri album, artis, dan hasil pencarian langsung bersama katalog streaming.',
    },
    anchorTagline: {
      en: 'Navidrome and Airsonic\nwithout extra bridges.',
      id: 'Navidrome dan Airsonic\nlangsung dari aplikasi.',
    },
    metricPrimary: 'Subsonic',
    metricSecondary: {
      en: 'Self-hosted collections',
      id: 'Koleksi server pribadi',
    },
    glowColor: 'rgba(182, 54, 108, 0.24)',
    image: `${ASSETS_BASE}/screenshots/showcase-opensubsonic.webp`,
    imageAlt: {
      en: 'BitChord Desktop Library view connected to an OpenSubsonic Navidrome server listing albums and artists',
      id: 'Tampilan Library BitChord Desktop terhubung ke server OpenSubsonic Navidrome menampilkan daftar album',
    },
  },
  {
    id: 'listen-together',
    indexLabel: '5',
    navLabel: { en: 'Listen Together', id: 'Listen Together' },
    title: {
      en: 'Shared rooms\nand Discord sync.',
      id: 'Ruang dengar\ndan status Discord.',
    },
    description: {
      en: 'Host or join synchronized Listen Together sessions overlayed on top of the player, alongside Discord Rich Presence displaying sample rate and artwork.',
      id: 'Buat atau gabung ke sesi Listen Together langsung di atas pemutar utama, ditemani Discord Rich Presence yang menampilkan sample rate, bitrate, dan sampul lagu.',
    },
    anchorTagline: {
      en: 'Synced playback rooms\nwith live audio specs.',
      id: 'Ruang dengar serentak\ndengan info kualitas audio.',
    },
    metricPrimary: 'Party',
    metricSecondary: {
      en: 'Room sync & Discord RPC',
      id: 'Sinkron ruang & Discord',
    },
    glowColor: 'rgba(255, 45, 85, 0.22)',
    image: `${ASSETS_BASE}/screenshots/showcase-listen-together.webp`,
    imageAlt: {
      en: 'BitChord Desktop Listen Together overlay dialog displayed on top of the main music player',
      id: 'Dialog overlay Listen Together di BitChord Desktop tampil di atas pemutar utama',
    },
  },
  {
    id: 'glass-settings',
    indexLabel: '6',
    navLabel: { en: 'Customization', id: 'Kustomisasi' },
    title: {
      en: 'Layered glass\nand desktop tools.',
      id: 'Kaca berlapis\ndan kontrol sistem.',
    },
    description: {
      en: 'Dial in Ambient Art Glow intensity per screen, organize appearance toggles into clear sub-panels, jump across libraries with the A-Z scrubber, and toggle fullscreen.',
      id: 'Atur intensitas Ambient Art Glow di tiap layar, rapikan sub-panel Appearance, telusuri daftar album panjang lewat bilah A-Z, dan gunakan mode layar penuh F11.',
    },
    anchorTagline: {
      en: 'MPRIS, SMTC, and\nlayered glass controls.',
      id: 'Dukungan MPRIS, SMTC,\ndan kustomisasi tampilan.',
    },
    metricPrimary: 'Desktop',
    metricSecondary: {
      en: 'Linux & Windows ready',
      id: 'Siap untuk Linux & Windows',
    },
    glowColor: 'rgba(205, 48, 128, 0.24)',
    image: `${ASSETS_BASE}/screenshots/showcase-settings.webp`,
    imageAlt: {
      en: 'BitChord Desktop Appearance settings with nested frosted glass controls and art glow sliders',
      id: 'Halaman pengaturan Appearance BitChord Desktop dengan kontrol frosted glass bertingkat',
    },
  },
]

export const LINUX_DISTROS: LinuxDistroSpec[] = [
  {
    id: 'apt',
    label: 'Ubuntu / Debian',
    title: 'APT Repository (Ubuntu / Debian / Mint / Pop!_OS)',
    command: [
      'curl -fsSL https://pkg-bitchord.efzyn.my.id/KEY.gpg \\',
      '  | sudo gpg --dearmor -o /usr/share/keyrings/bitchord-desktop.gpg',
      'echo "deb [arch=amd64 signed-by=/usr/share/keyrings/bitchord-desktop.gpg] https://pkg-bitchord.efzyn.my.id stable main" \\',
      '  | sudo tee /etc/apt/sources.list.d/bitchord-desktop.list',
      'sudo apt update && sudo apt install bitchord',
    ].join('\n'),
  },
  {
    id: 'dnf',
    label: 'Fedora / RHEL',
    title: 'DNF Repository (Fedora / RHEL / openSUSE)',
    command: [
      'sudo curl -fsSL https://pkg-bitchord.efzyn.my.id/bitchord.repo \\',
      '  -o /etc/yum.repos.d/bitchord-desktop.repo',
      'sudo dnf upgrade --refresh bitchord',
    ].join('\n'),
  },
  {
    id: 'aur',
    label: 'Arch / AUR',
    title: 'AUR Package (Arch Linux / CachyOS / EndeavourOS)',
    command: ['paru -S bitchord-desktop-bin', '# or: yay -S bitchord-desktop-bin'].join('\n'),
  },
  {
    id: 'portable',
    label: 'Portable',
    title: 'Offline Archives (.AppImage / .deb / .rpm / .pkg.tar.zst)',
  },
]

export const STORY_BEATS: StoryBeat[] = [
  {
    id: 'runtime',
    indexLabel: '1',
    navLabel: { en: 'Architecture', id: 'Arsitektur' },
    title: {
      en: 'Built natively\nwith Skiko UI.',
      id: 'Dibangun native\ndengan Skiko UI.',
    },
    description: {
      en: 'BitChord Desktop runs on Kotlin Multiplatform and Compose Desktop instead of an embedded browser, pairing GPU-rendered glass surfaces with responsive desktop performance.',
      id: 'BitChord Desktop berjalan di atas Kotlin Multiplatform dan Compose Desktop tanpa browser tertanam, memadukan permukaan kaca berakselerasi GPU dengan respons desktop yang gesit.',
    },
    metricPrimary: 'KMP',
    metricSecondary: { en: 'Compose + Skiko renderer', id: 'Mesin Compose + Skiko' },
    glowColor: 'rgba(255, 45, 85, 0.24)',
    specs: [
      { label: { en: 'UI Toolkit', id: 'Kerangka UI' }, value: 'Compose Multiplatform · Skiko Skia' },
      { label: { en: 'System Media', id: 'Kontrol Sistem' }, value: 'Linux MPRIS · Windows SMTC' },
      { label: { en: 'Distribution', id: 'Distribusi Paket' }, value: 'APT · DNF · AUR · AppImage · EXE / MSI' },
      { label: { en: 'Data Ownership', id: 'Kepemilikan Data' }, value: 'Local storage · Optional Drive PKCE' },
    ],
  },
  {
    id: 'audio',
    indexLabel: '2',
    navLabel: { en: 'Audio & DSP', id: 'Audio & DSP' },
    title: {
      en: 'Engineered for\ncleaner playback.',
      id: 'Dirancang untuk\npemutaran presisi.',
    },
    description: {
      en: 'A dedicated FFmpeg 7.1 decoding pipeline processes 32-bit float audio, handles background beat analysis via Aubio and ONNX, and delivers direct output to your DAC.',
      id: 'Pipeline dekode FFmpeg 7.1 memproses audio pada presisi 32-bit float, menganalisis tempo lewat Aubio JNI dan ONNX, lalu mengirim output langsung ke DAC.',
    },
    metricPrimary: 'FFmpeg 7.1',
    metricSecondary: { en: '32-bit Float + Direct Output', id: '32-bit Float + Output Langsung' },
    glowColor: 'rgba(218, 42, 118, 0.24)',
    specs: [
      { label: { en: 'Decoder Stack', id: 'Dekoder Audio' }, value: 'FFmpeg 7.1 · FLAC · ALAC · WAV' },
      { label: { en: 'Output Paths', id: 'Jalur Output' }, value: 'PipeWire · ALSA · WASAPI Exclusive / Push' },
      { label: { en: 'Transition Analysis', id: 'Analisis Transisi' }, value: 'Aubio JNI · ONNX Beat Tracking' },
      { label: { en: 'Social & Party', id: 'Sinkron & Sosial' }, value: 'Listen Together · Discord Rich Presence' },
    ],
  },
  {
    id: 'origins',
    indexLabel: '3',
    navLabel: { en: 'Credits & GPLv3', id: 'Kredit & Lisensi' },
    title: {
      en: 'Upstream roots,\nopen desktop.',
      id: 'Berakar terbuka,\ndikelola mandiri.',
    },
    description: {
      en: 'Adapted independently for Linux and Windows desktops from Kushagra Singh’s upstream BitChord project under GPLv3, with zero telemetry or advertising SDKs.',
      id: 'Diadaptasi secara mandiri untuk Linux dan Windows dari proyek BitChord karya Kushagra Singh berlisensi GPLv3, tanpa telemetri terpusat maupun iklan.',
    },
    metricPrimary: 'GPLv3',
    metricSecondary: { en: 'Community Maintained', id: 'Sumber Terbuka Bebas' },
    glowColor: 'rgba(182, 54, 108, 0.24)',
    specs: [
      { label: { en: 'Original Author', id: 'Pembuat Awal' }, value: 'Kushagra Singh · kushagrasinghx/BitChord' },
      { label: { en: 'Desktop Maintainer', id: 'Pengelola Desktop' }, value: '@efzynx · efzynx/BitChord-Desktop' },
      { label: { en: 'Party Relay Host', id: 'Server Ruang Dengar' }, value: 'party.bitchord-desktop.my.id · Cloudflared' },
      { label: { en: 'Source Repository', id: 'Repositori Kode' }, value: 'github.com/efzynx/BitChord-Desktop' },
    ],
  },
]

export const COMMUNITY_CARDS: CommunityCardSpec[] = [
  {
    id: 'discord',
    title: 'Discord',
    url: DISCORD_INVITE_URL,
    handle: 'discord.gg/wfwCUnfjdz',
    frontHint: { en: 'Community server', id: 'Server komunitas' },
    backHint: { en: 'Scan to join', id: 'Scan untuk gabung' },
    actionLabel: { en: 'Join Discord', id: 'Buka Discord' },
    glowColor: 'rgba(88, 101, 242, 0.26)',
    accentText: 'text-[#8ea1ff]',
  },
  {
    id: 'kofi',
    title: 'Ko-fi',
    url: KOFI_URL,
    handle: 'ko-fi.com/efzynx',
    frontHint: { en: 'Support maintainer', id: 'Dukung pengembang' },
    backHint: { en: 'Scan to support', id: 'Scan untuk dukung' },
    actionLabel: { en: 'Open Ko-fi', id: 'Buka Ko-fi' },
    glowColor: 'rgba(255, 45, 85, 0.28)',
    accentText: 'text-[#ff7a96]',
  },
  {
    id: 'trakteer',
    title: 'Trakteer',
    url: TRAKTEER_URL,
    handle: 'trakteer.id/efzyn',
    frontHint: { en: 'Support in IDR', id: 'Dukungan lokal IDR' },
    backHint: { en: 'Scan to treat', id: 'Scan untuk traktir' },
    actionLabel: { en: 'Open Trakteer', id: 'Buka Trakteer' },
    glowColor: 'rgba(220, 48, 66, 0.26)',
    accentText: 'text-[#ff7e88]',
  },
  {
    id: 'github',
    title: 'GitHub',
    url: `https://github.com/${REPO_SLUG}`,
    handle: 'efzynx/BitChord-Desktop',
    frontHint: { en: 'Source & issues', id: 'Kode & laporan' },
    backHint: { en: 'Scan to browse', id: 'Scan buka repo' },
    actionLabel: { en: 'Open GitHub', id: 'Buka GitHub' },
    glowColor: 'rgba(245, 245, 247, 0.16)',
    accentText: 'text-[#f5f5f7]',
  },
]

export const COPY = {
  en: {
    skipLink: 'Skip to main content',
    navShowcase: 'Showcase',
    navDownload: 'Download',
    navReleases: 'Releases',
    navAbout: 'About',
    navCommunity: 'Community',
    navGuide: 'Guide',
    ctaDownload: 'Download',
    ctaDownloadLatest: 'Download {ver}',
    viewReleaseNotes: 'Release notes',
    chooseView: 'Choose view:',
    prevScreen: 'Previous UI screen',
    nextScreen: 'Next UI screen',
    nextPrefix: 'Next:',
    holdHint: 'Press and drag UI to tilt in 3D  ·  Scroll to flip stage',
    heldHintActive: 'Tilting in 3D  ·  Release to settle',
    installHeading: 'Install on your OS.',
    installSub: 'Official repositories for Linux and standalone installers for Windows ({ver} available).',
    linuxHeading: 'Linux',
    windowsHeading: 'Windows',
    detectedBadge: 'Your OS',
    copyBtn: 'Copy',
    copiedBtn: 'Copied',
    portableNote: 'Direct packages fetched from the latest GitHub release alongside SHA256SUMS.txt.',
    allReleases: 'Latest releases & changelog',
    storyNextChapter: 'Next: Community & QR',
    manualHeading: 'Manual offline steps',
    communityHeading: 'Community & support.',
    communitySub: 'Hover or tap a card to reveal its QR code, or drag it around to test the spring physics.',
    flipBack: 'Flip card back',
    footerLicense: 'BitChord Desktop · GPLv3 · Maintained by efzynx (upstream: Kushagra Singh)',
    footerReleases: 'Releases',
    footerPrivacy: 'Privacy Policy',
    footerTerms: 'Terms of Service',
    footerSource: 'Source Code',
    footerGuide: 'User Guide',
  },
  id: {
    skipLink: 'Lewati ke konten utama',
    navShowcase: 'Showcase',
    navDownload: 'Unduh',
    navReleases: 'Rilis',
    navAbout: 'Tentang',
    navCommunity: 'Komunitas',
    navGuide: 'Panduan',
    ctaDownload: 'Unduh',
    ctaDownloadLatest: 'Unduh {ver}',
    viewReleaseNotes: 'Catatan rilis',
    chooseView: 'Pilih layar:',
    prevScreen: 'Layar UI sebelumnya',
    nextScreen: 'Layar UI berikutnya',
    nextPrefix: 'Berikutnya:',
    holdHint: 'Tekan dan seret UI untuk memiringkan 3D  ·  Scroll untuk flip layar',
    heldHintActive: 'Mode miring 3D aktif  ·  Lepas untuk kembali seimbang',
    installHeading: 'Pasang di perangkat.',
    installSub: 'Repositori resmi untuk Linux dan installer mandiri untuk Windows (tersedia {ver}).',
    linuxHeading: 'Linux',
    windowsHeading: 'Windows',
    detectedBadge: 'Sistem Anda',
    copyBtn: 'Salin',
    copiedBtn: 'Tersalin',
    portableNote: 'Berkas langsung diambil dari rilis stabil terbaru di GitHub beserta SHA256SUMS.txt.',
    allReleases: 'Lihat rilis & pembaruan',
    storyNextChapter: 'Berikutnya: Komunitas & QR',
    manualHeading: 'Langkah instalasi manual',
    communityHeading: 'Komunitas & dukungan.',
    communitySub: 'Arahkan kursor atau ketuk kartu untuk memindai kode QR, atau seret ke arah mana pun.',
    flipBack: 'Balik kartu',
    footerLicense: 'BitChord Desktop · GPLv3 · Dikelola efzynx (kredit hulu: Kushagra Singh)',
    footerReleases: 'Rilis',
    footerPrivacy: 'Kebijakan Privasi',
    footerTerms: 'Ketentuan Layanan',
    footerSource: 'Kode Sumber',
    footerGuide: 'Panduan Pengguna',
  },
} as const
