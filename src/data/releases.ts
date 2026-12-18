import { ASSETS_BASE, REPO_SLUG, type Locale } from './showcase'

export interface GitHubReleaseAsset {
  name: string
  browser_download_url: string
  size?: number
}

export interface GitHubRelease {
  id: number
  tag_name: string
  name: string | null
  body: string | null
  html_url: string
  published_at: string
  draft: boolean
  prerelease: boolean
  assets: GitHubReleaseAsset[]
}

export interface ClassifiedAsset {
  name: string
  url: string
  sizeLabel: string
  tag: string
}

export interface ClassifiedAssetsGroup {
  linux: ClassifiedAsset[]
  windows: ClassifiedAsset[]
  verification: ClassifiedAsset[]
}

export type NotesBlock =
  | { type: 'heading'; level: 2 | 3; text: string }
  | { type: 'paragraph'; text: string }
  | { type: 'list'; items: string[] }

export function formatBytes(bytes?: number): string {
  if (!bytes || bytes <= 0) return ''
  const mb = bytes / (1024 * 1024)
  if (mb < 0.1) {
    const kb = Math.max(1, Math.round(bytes / 1024))
    return `${kb} KB`
  }
  return `${mb.toFixed(1)} MB`
}

export function classifyReleaseAssets(assets: GitHubReleaseAsset[] = []): ClassifiedAssetsGroup {
  const linux: ClassifiedAsset[] = []
  const windows: ClassifiedAsset[] = []
  const verification: ClassifiedAsset[] = []

  for (const asset of assets) {
    const lower = asset.name.toLowerCase()
    const sz = formatBytes(asset.size)

    if (lower.endsWith('.exe')) {
      windows.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'Setup EXE',
        tag: 'Recommended',
      })
    } else if (lower.endsWith('.msi')) {
      windows.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'MSI Installer',
        tag: 'MSI',
      })
    } else if (lower.includes('windows-portable') && lower.endsWith('.zip')) {
      windows.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'Portable ZIP',
        tag: 'ZIP',
      })
    } else if (lower.endsWith('.appimage')) {
      linux.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'AppImage',
        tag: 'AppImage',
      })
    } else if (lower.endsWith('.deb')) {
      linux.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'Debian / Ubuntu',
        tag: 'DEB',
      })
    } else if (lower.endsWith('.rpm')) {
      linux.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'Fedora / RHEL',
        tag: 'RPM',
      })
    } else if (lower.endsWith('.pkg.tar.zst')) {
      linux.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'Arch Linux',
        tag: 'Arch',
      })
    } else if (lower.includes('sha256') || lower.endsWith('.sig') || lower.endsWith('.asc')) {
      verification.push({
        name: asset.name,
        url: asset.browser_download_url,
        sizeLabel: sz || 'Checksum',
        tag: 'SHA256',
      })
    }
  }

  return { linux, windows, verification }
}

export function resolveBannerForTag(tagName: string, body?: string | null): string | null {
  if (body) {
    const rawMatch = body.match(/https:\/\/raw\.githubusercontent\.com\/[^\s"')>]+?\.(?:webp|png|jpe?g)/i)
    if (rawMatch) return rawMatch[0]
  }
  const cleanTag = tagName.replace(/^v/i, 'v')
  if (/^v?\d+\.\d+/.test(cleanTag)) {
    const normalized = cleanTag.startsWith('v') ? cleanTag : `v${cleanTag}`
    const majorMinorPatch = normalized.split('-')[0]
    return `${ASSETS_BASE}/banners/banner-${majorMinorPatch}-bd.webp`
  }
  return null
}

/**
 * Strips raw HTML banner wrappers and converts GitHub Release markdown notes
 * into structured display blocks without injecting untrusted HTML.
 */
export function parseReleaseNotes(markdown?: string | null): NotesBlock[] {
  if (!markdown) return []

  const cleaned = markdown
    .replace(/<p\b[^>]*>[\s\S]*?<\/p>/gi, '\n')
    .replace(/<img\b[^>]*>/gi, '')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<[^>]+>/g, '')
    .replace(/<!--[\s\S]*?-->/g, '')

  const lines = cleaned.split(/\r?\n/)
  const blocks: NotesBlock[] = []
  let listItems: string[] = []
  let paragraphLines: string[] = []

  const flushList = () => {
    if (listItems.length > 0) {
      blocks.push({ type: 'list', items: listItems })
      listItems = []
    }
  }

  const flushParagraph = () => {
    if (paragraphLines.length > 0) {
      const joined = paragraphLines.join(' ').trim()
      if (joined && !isVerificationLine(joined)) {
        blocks.push({ type: 'paragraph', text: joined })
      }
      paragraphLines = []
    }
  }

  for (const rawLine of lines) {
    const line = rawLine.trim()

    if (!line || /^---+$/.test(line) || /^\|.*\|$/.test(line)) {
      flushList()
      flushParagraph()
      continue
    }

    const headingMatch = line.match(/^(#{1,4})\s+(.+)$/)
    if (headingMatch) {
      const headingText = headingMatch[2].trim()
      if (/^(downloads?\s*(&|and)?\s*packages?|verification|checksum|sha256)/i.test(headingText)) {
        flushList()
        flushParagraph()
        break
      }
      if (blocks.length === 0 && /^BitChord Desktop\s+v?\d/i.test(headingText)) {
        continue
      }
      flushList()
      flushParagraph()
      const level = headingMatch[1].length <= 2 ? 2 : 3
      blocks.push({ type: 'heading', level, text: headingText })
      continue
    }

    const bulletMatch = line.match(/^[-*+]\s+(.+)$/)
    if (bulletMatch) {
      flushParagraph()
      listItems.push(bulletMatch[1].trim())
      continue
    }

    flushList()
    paragraphLines.push(line)
  }

  flushList()
  flushParagraph()
  return blocks
}

function isVerificationLine(text: string): boolean {
  return /^(verify|sha256|sha-256sums)/i.test(text)
}

export const FALLBACK_RELEASES: GitHubRelease[] = [
  {
    id: 3,
    tag_name: 'v1.11.12',
    name: 'BitChord Desktop v1.11.12 - Winter & Christmas Edition',
    body: [
      '## Highlights',
      '- Winter & Christmas Edition themes with Auto seasonal scheduling (December through February), manual Winter Frost and Christmas Cozy overrides, and an Off toggle.',
      '- Static, asymmetric SkSL frosted-glass crystallization and window-pane hoarfrost shaders plus hanging ice crystal star ornaments and snowfall density presets (Off, Light, Medium, Heavy).',
      '- Handcrafted vector Christmas tree with wrapped gifts, draped fairy-light garlands with silk baubles, sidebar pine/holly ornaments, and full Main Player coverage (Default and Turntable modes).',
      '- Expandable Advanced seasonal sliders in Appearance settings for Frost intensity (25%–200%), Frost area width (40%–200%), Winter crystal ornaments (0%–200%), Christmas ornaments & lights (0%–200%), and Festive warmth & glow (25%–200%).',
    ].join('\n'),
    html_url: `https://github.com/${REPO_SLUG}/releases/tag/v1.11.12`,
    published_at: '2026-12-18T14:00:00Z',
    draft: false,
    prerelease: false,
    assets: [
      {
        name: 'BitChord-1.11.12.exe',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/BitChord-1.11.12.exe`,
      },
      {
        name: 'BitChord-1.11.12.msi',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/BitChord-1.11.12.msi`,
      },
      {
        name: 'BitChord-1.11.12-windows-portable.zip',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/BitChord-1.11.12-windows-portable.zip`,
      },
      {
        name: 'BitChord-1.11.12-x86_64.AppImage',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/BitChord-1.11.12-x86_64.AppImage`,
      },
      {
        name: 'bitchord_1.11.12_amd64.deb',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/bitchord_1.11.12_amd64.deb`,
      },
      {
        name: 'bitchord-1.11.12.x86_64.rpm',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/bitchord-1.11.12.x86_64.rpm`,
      },
      {
        name: 'bitchord-1.11.12-1-x86_64.pkg.tar.zst',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.12/bitchord-1.11.12-1-x86_64.pkg.tar.zst`,
      },
    ],
  },
  {
    id: 2,
    tag_name: 'v1.11.1',
    name: 'BitChord Desktop v1.11.1',
    body: [
      '## Highlights',
      '- Synchronized with upstream BitChord v1.11.1: InnerTubeX 0.14.0 stream engine, automatic IPv4 network remembering, parallel hedged stream starts, new Music Video fallbacks, Home chip filters, [bg:] background vocals, and Discord/addon stability fixes.',
      '- Added Remove track from playlist (local and YouTube playlists), Auto re-sync YouTube account, Include synced lyrics in lossless downloads, and Copy log diagnostics in song menus.',
      '- Fixed the A-Z alphabet scrollbar jump offset so the first matching row stays visible beneath floating sticky headers.',
    ].join('\n'),
    html_url: `https://github.com/${REPO_SLUG}/releases/tag/v1.11.1`,
    published_at: '2026-12-18T00:00:00Z',
    draft: false,
    prerelease: false,
    assets: [
      {
        name: 'BitChord-1.11.1.exe',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/BitChord-1.11.1.exe`,
      },
      {
        name: 'BitChord-1.11.1.msi',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/BitChord-1.11.1.msi`,
      },
      {
        name: 'BitChord-1.11.1-windows-portable.zip',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/BitChord-1.11.1-windows-portable.zip`,
      },
      {
        name: 'BitChord-1.11.1-x86_64.AppImage',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/BitChord-1.11.1-x86_64.AppImage`,
      },
      {
        name: 'bitchord_1.11.1_amd64.deb',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/bitchord_1.11.1_amd64.deb`,
      },
      {
        name: 'bitchord-1.11.1.x86_64.rpm',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/bitchord-1.11.1.x86_64.rpm`,
      },
      {
        name: 'bitchord-1.11.1-1-x86_64.pkg.tar.zst',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.11.1/bitchord-1.11.1-1-x86_64.pkg.tar.zst`,
      },
    ],
  },
  {
    id: 1,
    tag_name: 'v1.10.4',
    name: 'BitChord Desktop v1.10.4',
    body: [
      '## Highlights',
      '- Restores Discord Rich Presence cover artwork lookup using public catalog metadata without leaking private LAN or OpenSubsonic stream URLs.',
      '- Refreshes Fedora DNF upgrade instructions with explicit metadata refresh.',
    ].join('\n'),
    html_url: `https://github.com/${REPO_SLUG}/releases/tag/v1.10.4`,
    published_at: '2026-12-15T00:00:00Z',
    draft: false,
    prerelease: false,
    assets: [
      {
        name: 'BitChord-1.10.4.exe',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/BitChord-1.10.4.exe`,
      },
      {
        name: 'BitChord-1.10.4.msi',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/BitChord-1.10.4.msi`,
      },
      {
        name: 'BitChord-1.10.4-windows-portable.zip',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/BitChord-1.10.4-windows-portable.zip`,
      },
      {
        name: 'BitChord-1.10.4-x86_64.AppImage',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/BitChord-1.10.4-x86_64.AppImage`,
      },
      {
        name: 'bitchord_1.10.4_amd64.deb',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/bitchord_1.10.4_amd64.deb`,
      },
      {
        name: 'bitchord-1.10.4.x86_64.rpm',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/bitchord-1.10.4.x86_64.rpm`,
      },
      {
        name: 'bitchord-1.10.4-1-x86_64.pkg.tar.zst',
        browser_download_url: `https://github.com/${REPO_SLUG}/releases/download/v1.10.4/bitchord-1.10.4-1-x86_64.pkg.tar.zst`,
      },
    ],
  },
]

export async function fetchGitHubReleases(signal?: AbortSignal): Promise<GitHubRelease[]> {
  const response = await fetch(`https://api.github.com/repos/${REPO_SLUG}/releases?per_page=15`, {
    headers: { Accept: 'application/vnd.github+json' },
    signal,
  })
  if (!response.ok) {
    throw new Error(`GitHub Releases API returned ${response.status}`)
  }
  const data = (await response.json()) as GitHubRelease[]
  if (!Array.isArray(data)) {
    throw new Error('Unexpected GitHub Releases response shape')
  }
  return data.filter((r) => !r.draft)
}

export const RELEASES_COPY: Record<
  Locale,
  {
    docTitle: string
    navHome: string
    navReleases: string
    navPrivacy: string
    navTerms: string
    navDownload: string
    backHome: string
    pageHeading: string
    pageSubtitle: string
    loadingStatus: string
    loadedStatus: string
    fallbackNotice: string
    filterStable: string
    filterAll: string
    latestBadge: string
    prereleaseBadge: string
    publishedLabel: string
    highlightsHeading: string
    noNotesFallback: string
    downloadForLatest: string
    linuxGroup: string
    windowsGroup: string
    checksumGroup: string
    historyHeading: string
    viewOnGithub: string
    allOnGithub: string
    showDetails: string
    hideDetails: string
    emptyFilter: string
    packagesCount: string
    footerCopy: string
    footerSource: string
    footerGuide: string
  }
> = {
  en: {
    docTitle: 'Releases & Changelog — BitChord Desktop',
    navHome: 'Home',
    navReleases: 'Releases',
    navPrivacy: 'Privacy',
    navTerms: 'Terms',
    navDownload: 'Download',
    backHome: 'Back to Showcase',
    pageHeading: 'Releases & Changelog',
    pageSubtitle: 'Latest builds, release notes, and desktop packages fetched from GitHub Releases.',
    loadingStatus: 'Loading release notes and installer assets from GitHub.',
    loadedStatus: 'Releases loaded.',
    fallbackNotice: 'Unable to reach GitHub right now. Showing cached release details.',
    filterStable: 'Stable only',
    filterAll: 'Include Beta / RC',
    latestBadge: 'Latest Stable',
    prereleaseBadge: 'Pre-release',
    publishedLabel: 'Published',
    highlightsHeading: 'Release Notes',
    noNotesFallback: 'Full notes and commit summary are published on GitHub.',
    downloadForLatest: 'Installers & Packages',
    linuxGroup: 'Linux Packages',
    windowsGroup: 'Windows Installers',
    checksumGroup: 'Verification',
    historyHeading: 'Previous Releases',
    viewOnGithub: 'View release on GitHub',
    allOnGithub: 'All releases on GitHub',
    showDetails: 'View notes & files',
    hideDetails: 'Hide details',
    emptyFilter: 'No releases match the selected filter.',
    packagesCount: 'files',
    footerCopy: 'BitChord Desktop · GPLv3 · Maintained by efzynx (upstream: Kushagra Singh)',
    footerSource: 'Source Code',
    footerGuide: 'User Guide',
  },
  id: {
    docTitle: 'Rilis & Catatan Perubahan — BitChord Desktop',
    navHome: 'Beranda',
    navReleases: 'Rilis',
    navPrivacy: 'Privasi',
    navTerms: 'Ketentuan',
    navDownload: 'Unduh',
    backHome: 'Kembali ke Showcase',
    pageHeading: 'Rilis & Pembaruan',
    pageSubtitle: 'Daftar versi terbaru, catatan perubahan, dan paket instalasi langsung dari GitHub Releases.',
    loadingStatus: 'Memuat daftar rilis dan paket dari GitHub.',
    loadedStatus: 'Daftar rilis selesai dimuat.',
    fallbackNotice: 'Tidak dapat terhubung ke GitHub saat ini. Menampilkan data rilis cadangan.',
    filterStable: 'Versi Stabil',
    filterAll: 'Sertakan Beta / RC',
    latestBadge: 'Rilis Stabil Terbaru',
    prereleaseBadge: 'Pra-rilis',
    publishedLabel: 'Dirilis pada',
    highlightsHeading: 'Catatan Rilis',
    noNotesFallback: 'Catatan rilis lengkap tersedia di halaman GitHub Release terkait.',
    downloadForLatest: 'Paket & Installer',
    linuxGroup: 'Paket Linux',
    windowsGroup: 'Installer Windows',
    checksumGroup: 'Verifikasi',
    historyHeading: 'Riwayat Rilis',
    viewOnGithub: 'Buka di GitHub',
    allOnGithub: 'Semua rilis di GitHub',
    showDetails: 'Lihat catatan & file',
    hideDetails: 'Tutup detail',
    emptyFilter: 'Tidak ada rilis untuk filter yang dipilih.',
    packagesCount: 'berkas',
    footerCopy: 'BitChord Desktop · GPLv3 · Dikelola efzynx (kredit hulu: Kushagra Singh)',
    footerSource: 'Kode Sumber',
    footerGuide: 'Panduan Pengguna',
  },
}
