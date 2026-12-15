import { Fragment, useEffect, useId, useMemo, useRef, useState, type ReactNode } from 'react'
import { AnimatePresence, motion, useMotionTemplate, useMotionValue, useReducedMotion, useScroll } from 'motion/react'
import {
  ArrowLeft,
  ArrowUpRight,
  ChevronDown,
  Download,
  ExternalLink,
  Menu,
  Package,
  ShieldCheck,
  Tag,
  X,
} from 'lucide-react'
import { BrandMark } from './BrandMark'
import { DISCORD_INVITE_URL, KOFI_URL, REPO_SLUG, TRAKTEER_URL, type Locale } from '../data/showcase'
import {
  FALLBACK_RELEASES,
  RELEASES_COPY,
  classifyReleaseAssets,
  fetchGitHubReleases,
  parseReleaseNotes,
  resolveBannerForTag,
  type ClassifiedAsset,
  type GitHubRelease,
} from '../data/releases'

const EASE_OUT = [0.16, 1, 0.3, 1] as const

function renderInlineMarkdown(text: string): ReactNode[] {
  const parts: ReactNode[] = []
  const tokenRegex = /(\*\*[^*]+\*\*|`[^`]+`|\[[^\]]+\]\([^)]+\))/g
  let lastIndex = 0
  let match: RegExpExecArray | null

  while ((match = tokenRegex.exec(text)) !== null) {
    if (match.index > lastIndex) {
      parts.push(text.slice(lastIndex, match.index))
    }
    const token = match[0]
    if (token.startsWith('**') && token.endsWith('**')) {
      parts.push(
        <strong key={match.index} className="font-semibold text-[#f5f5f7]">
          {token.slice(2, -2)}
        </strong>
      )
    } else if (token.startsWith('`') && token.endsWith('`')) {
      parts.push(
        <code
          key={match.index}
          className="rounded-md border border-white/12 bg-black/60 px-1.5 py-0.5 font-[var(--font-mono)] text-[0.86em] text-[#ff91a9]"
        >
          {token.slice(1, -1)}
        </code>
      )
    } else if (token.startsWith('[')) {
      const linkMatch = token.match(/^\[([^\]]+)\]\((https?:\/\/[^)]+)\)$/)
      if (linkMatch) {
        parts.push(
          <a
            key={match.index}
            href={linkMatch[2]}
            target="_blank"
            rel="noopener noreferrer"
            className="text-[#ff7a96] underline decoration-[#ff2d55]/50 underline-offset-4 hover:text-[#ff2d55]"
          >
            {linkMatch[1]}
          </a>
        )
      } else {
        parts.push(token)
      }
    }
    lastIndex = tokenRegex.lastIndex
  }

  if (lastIndex < text.length) {
    parts.push(text.slice(lastIndex))
  }
  return parts.map((node, i) => <Fragment key={i}>{node}</Fragment>)
}

function formatReleaseDate(isoDate: string, locale: Locale): string {
  const parsed = new Date(isoDate)
  if (Number.isNaN(parsed.getTime())) return isoDate
  return new Intl.DateTimeFormat(locale === 'id' ? 'id-ID' : 'en-US', {
    dateStyle: 'long',
  }).format(parsed)
}

function AssetDownloadRow({ asset, primary }: { asset: ClassifiedAsset; primary?: boolean }) {
  return (
    <a
      href={asset.url}
      className="flex min-w-0 items-center justify-between gap-3 rounded-2xl border border-white/10 bg-white/[0.035] px-4 py-3 transition-colors hover:border-white/24 hover:bg-white/[0.07]"
    >
      <div className="min-w-0 flex-1">
        <div className="truncate text-[0.92rem] font-semibold text-[#f5f5f7]">{asset.name}</div>
        <div className="text-[0.76rem] text-white/48">{asset.sizeLabel}</div>
      </div>
      <span
        className={`inline-flex shrink-0 items-center gap-1.5 text-[0.8rem] font-semibold ${
          primary ? 'text-[#ff2d55]' : 'text-[#ff7a96]'
        }`}
      >
        {asset.tag}
        <Download className="h-3.5 w-3.5" aria-hidden="true" />
      </span>
    </a>
  )
}

function ReleaseNotesContent({ body, emptyLabel }: { body: string | null; emptyLabel: string }) {
  const blocks = useMemo(() => parseReleaseNotes(body), [body])

  if (blocks.length === 0) {
    return <p className="text-[0.95rem] leading-[1.65] text-white/62">{emptyLabel}</p>
  }

  return (
    <div className="legal-prose flex flex-col gap-3.5 max-w-[68ch]">
      {blocks.map((block, idx) => {
        if (block.type === 'heading') {
          if (block.level === 2) {
            return (
              <h3
                key={idx}
                className="legal-heading pt-1 text-[1.12rem] font-bold tracking-[-0.015em] text-[#f5f5f7]"
              >
                {block.text}
              </h3>
            )
          }
          return (
            <h4 key={idx} className="pt-0.5 text-[0.98rem] font-semibold text-white/90">
              {block.text}
            </h4>
          )
        }
        if (block.type === 'list') {
          return (
            <ul
              key={idx}
              className="flex flex-col gap-2 pl-5 list-disc text-[0.94rem] leading-[1.66] text-white/74"
            >
              {block.items.map((item, liIdx) => (
                <li key={liIdx}>{renderInlineMarkdown(item)}</li>
              ))}
            </ul>
          )
        }
        return (
          <p key={idx} className="text-[0.95rem] leading-[1.66] text-white/74">
            {renderInlineMarkdown(block.text)}
          </p>
        )
      })}
    </div>
  )
}

function FeaturedReleaseCard({
  release,
  locale,
  reducedMotion,
}: {
  release: GitHubRelease
  locale: Locale
  reducedMotion: boolean
}) {
  const t = RELEASES_COPY[locale]
  const cardRef = useRef<HTMLElement>(null)
  const glowX = useMotionValue(50)
  const glowY = useMotionValue(25)
  const spotlight = useMotionTemplate`radial-gradient(640px circle at ${glowX}% ${glowY}%, rgba(255,45,85,0.14), transparent 68%)`

  const bannerCandidate = resolveBannerForTag(release.tag_name, release.body)
  const [bannerVisible, setBannerVisible] = useState(Boolean(bannerCandidate))
  useEffect(() => {
    setBannerVisible(Boolean(bannerCandidate))
  }, [bannerCandidate])

  const assets = useMemo(() => classifyReleaseAssets(release.assets), [release.assets])

  return (
    <motion.article
      ref={cardRef}
      aria-labelledby="featured-release-title"
      initial={reducedMotion ? false : { opacity: 0, y: 20 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.44, ease: EASE_OUT }}
      onPointerMove={(e) => {
        if (reducedMotion || e.pointerType !== 'mouse' || !cardRef.current) return
        const rect = cardRef.current.getBoundingClientRect()
        glowX.set(((e.clientX - rect.left) / rect.width) * 100)
        glowY.set(((e.clientY - rect.top) / rect.height) * 100)
      }}
      className="relative overflow-hidden rounded-3xl border border-white/14 bg-[#090b12]/90 shadow-[0_32px_84px_rgba(0,0,0,0.8)] backdrop-blur-xl"
    >
      {!reducedMotion && (
        <motion.div
          aria-hidden="true"
          style={{ background: spotlight }}
          className="pointer-events-none absolute inset-0"
        />
      )}

      {bannerCandidate && bannerVisible && (
        <div className="relative flex justify-center border-b border-white/10 bg-[#05060b]">
          <img
            src={bannerCandidate}
            alt={`BitChord Desktop ${release.tag_name} banner`}
            width={2560}
            height={1440}
            loading="eager"
            onError={() => setBannerVisible(false)}
            className="block w-full max-h-[480px] object-contain select-none"
          />
        </div>
      )}

      <div className="relative z-10 flex flex-col gap-7 p-[clamp(1.35rem,2.6vw,2.5rem)]">
        {/* Title & Metadata Header */}
        <div className="flex flex-col gap-4 border-b border-white/10 pb-6 sm:flex-row sm:items-start sm:justify-between">
          <div className="flex flex-col gap-2.5">
            <div className="flex flex-wrap items-center gap-2.5">
              <span className="inline-flex items-center gap-1.5 rounded-full border border-[#ff2d55]/45 bg-[#ff2d55]/15 px-3 py-1 text-[0.78rem] font-semibold text-[#ff8aa2]">
                <Tag className="h-3.5 w-3.5" aria-hidden="true" />
                <span className="tabular-nums">{release.tag_name}</span>
              </span>
              <span className="rounded-full border border-white/12 bg-white/[0.05] px-3 py-1 text-[0.78rem] font-medium text-white/75">
                {release.prerelease ? t.prereleaseBadge : t.latestBadge}
              </span>
              <span className="text-[0.84rem] text-white/50">
                {t.publishedLabel}{' '}
                <time dateTime={release.published_at} className="text-white/75">
                  {formatReleaseDate(release.published_at, locale)}
                </time>
              </span>
            </div>

            <h2
              id="featured-release-title"
              className="legal-heading text-[clamp(1.45rem,1.1rem+1vw,2.1rem)] font-bold tracking-[-0.025em] text-[#f5f5f7]"
            >
              {release.name || `BitChord Desktop ${release.tag_name}`}
            </h2>
          </div>

          <a
            href={release.html_url}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex w-fit shrink-0 items-center gap-1.5 rounded-full border border-white/15 bg-white/[0.06] px-4 py-2 text-[0.85rem] font-semibold text-white transition-colors hover:border-[#ff2d55]/55 hover:bg-white/[0.11]"
          >
            <span>{t.viewOnGithub}</span>
            <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
          </a>
        </div>

        {/* Two-column Notes + Direct Packages */}
        <div className="grid grid-cols-1 items-start gap-8 lg:grid-cols-[1.1fr_0.9fr]">
          <div className="flex min-w-0 flex-col gap-3">
            <h3 className="text-[0.86rem] font-semibold uppercase tracking-wider text-white/50">
              {t.highlightsHeading}
            </h3>
            <ReleaseNotesContent body={release.body} emptyLabel={t.noNotesFallback} />
          </div>

          <div className="flex min-w-0 flex-col gap-5 rounded-2xl border border-white/10 bg-black/45 p-4 sm:p-5">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <div className="inline-flex items-center gap-2 text-[0.95rem] font-bold text-[#f5f5f7]">
                <Package className="h-4 w-4 text-[#ff7a96]" aria-hidden="true" />
                <span>{t.downloadForLatest}</span>
              </div>
              <span className="tabular-nums text-[0.78rem] text-white/45">
                {release.assets.length} {t.packagesCount}
              </span>
            </div>

            {assets.windows.length > 0 && (
              <div className="flex flex-col gap-2">
                <h4 className="text-[0.78rem] font-semibold uppercase tracking-wider text-white/48">
                  {t.windowsGroup}
                </h4>
                <div className="flex flex-col gap-2">
                  {assets.windows.map((asset, i) => (
                    <AssetDownloadRow key={asset.name} asset={asset} primary={i === 0} />
                  ))}
                </div>
              </div>
            )}

            {assets.linux.length > 0 && (
              <div className="flex flex-col gap-2">
                <h4 className="text-[0.78rem] font-semibold uppercase tracking-wider text-white/48">
                  {t.linuxGroup}
                </h4>
                <div className="flex flex-col gap-2">
                  {assets.linux.map((asset) => (
                    <AssetDownloadRow key={asset.name} asset={asset} />
                  ))}
                </div>
              </div>
            )}

            {assets.verification.length > 0 && (
              <div className="flex flex-col gap-2">
                <h4 className="inline-flex items-center gap-1.5 text-[0.78rem] font-semibold uppercase tracking-wider text-white/48">
                  <ShieldCheck className="h-3.5 w-3.5 text-[#ff7a96]" aria-hidden="true" />
                  <span>{t.checksumGroup}</span>
                </h4>
                <div className="flex flex-col gap-2">
                  {assets.verification.map((asset) => (
                    <AssetDownloadRow key={asset.name} asset={asset} />
                  ))}
                </div>
              </div>
            )}
          </div>
        </div>
      </div>
    </motion.article>
  )
}

function HistoryReleaseRow({
  release,
  locale,
  reducedMotion,
}: {
  release: GitHubRelease
  locale: Locale
  reducedMotion: boolean
}) {
  const t = RELEASES_COPY[locale]
  const [expanded, setExpanded] = useState(false)
  const panelId = useId()
  const assets = useMemo(() => classifyReleaseAssets(release.assets), [release.assets])
  const allPackages = [...assets.windows, ...assets.linux, ...assets.verification]

  return (
    <article className="rounded-3xl border border-white/10 bg-[#080a10]/85 transition-colors hover:border-white/20">
      <div className="flex flex-wrap items-center justify-between gap-4 p-[clamp(1.1rem,1.8vw,1.6rem)]">
        <div className="flex flex-col gap-1.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className="tabular-nums rounded-full border border-white/14 bg-white/[0.06] px-2.5 py-0.5 text-[0.78rem] font-semibold text-[#f5f5f7]">
              {release.tag_name}
            </span>
            {release.prerelease && (
              <span className="rounded-full border border-amber-400/35 bg-amber-400/12 px-2.5 py-0.5 text-[0.74rem] font-medium text-amber-200">
                {t.prereleaseBadge}
              </span>
            )}
            <time dateTime={release.published_at} className="text-[0.82rem] text-white/48">
              {formatReleaseDate(release.published_at, locale)}
            </time>
          </div>
          <h3 className="text-[1.08rem] font-bold text-[#f5f5f7]">
            {release.name || `BitChord Desktop ${release.tag_name}`}
          </h3>
        </div>

        <div className="flex items-center gap-3">
          <a
            href={release.html_url}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1 rounded-full border border-white/12 bg-white/[0.04] px-3.5 py-1.5 text-[0.8rem] font-medium text-white/75 transition-colors hover:border-white/25 hover:text-white"
          >
            <span>GitHub</span>
            <ExternalLink className="h-3 w-3" aria-hidden="true" />
          </a>
          <button
            type="button"
            aria-expanded={expanded}
            aria-controls={panelId}
            onClick={() => setExpanded((prev) => !prev)}
            className="inline-flex items-center gap-1.5 rounded-full border border-white/12 bg-white/[0.06] px-3.5 py-1.5 text-[0.82rem] font-semibold text-[#ff7a96] transition-colors hover:border-[#ff2d55]/45 hover:bg-[#ff2d55]/14"
          >
            <span>{expanded ? t.hideDetails : t.showDetails}</span>
            <motion.span
              animate={{ rotate: expanded ? 180 : 0 }}
              transition={{ type: 'spring', stiffness: 360, damping: 28 }}
              className="inline-flex"
            >
              <ChevronDown className="h-3.5 w-3.5" aria-hidden="true" />
            </motion.span>
          </button>
        </div>
      </div>

      <AnimatePresence initial={false}>
        {expanded && (
          <motion.div
            id={panelId}
            initial={reducedMotion ? { opacity: 1, height: 'auto' } : { opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            transition={{ duration: reducedMotion ? 0.1 : 0.25, ease: EASE_OUT }}
            className="overflow-hidden"
          >
            <div className="grid grid-cols-1 gap-6 border-t border-white/10 px-[clamp(1.1rem,1.8vw,1.6rem)] py-5 lg:grid-cols-[1.15fr_0.85fr]">
              <div className="min-w-0">
                <ReleaseNotesContent body={release.body} emptyLabel={t.noNotesFallback} />
              </div>
              {allPackages.length > 0 && (
                <div className="flex min-w-0 flex-col gap-2">
                  {allPackages.map((asset) => (
                    <AssetDownloadRow key={asset.name} asset={asset} />
                  ))}
                </div>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </article>
  )
}

export function ReleasesPage() {
  const reducedMotion = !!useReducedMotion()
  const [locale, setLocale] = useState<Locale>(() => {
    const saved = window.localStorage.getItem('bitchord-site-locale') || window.localStorage.getItem('bitchord_lang')
    if (saved === 'en' || saved === 'id') return saved
    return navigator.language.toLowerCase().startsWith('id') ? 'id' : 'en'
  })
  const [releases, setReleases] = useState<GitHubRelease[]>(FALLBACK_RELEASES)
  const [loading, setLoading] = useState(true)
  const [usingFallback, setUsingFallback] = useState(false)
  const [includePrerelease, setIncludePrerelease] = useState(false)
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)

  const { scrollYProgress } = useScroll()
  const t = RELEASES_COPY[locale]
  const mobileMenuId = useId()

  useEffect(() => {
    document.title = t.docTitle
    document.documentElement.lang = locale
    window.localStorage.setItem('bitchord-site-locale', locale)
    window.localStorage.setItem('bitchord_lang', locale)
  }, [locale, t.docTitle])

  useEffect(() => {
    const controller = new AbortController()
    setLoading(true)
    fetchGitHubReleases(controller.signal)
      .then((list) => {
        if (list.length > 0) {
          setReleases(list)
          setUsingFallback(false)
        } else {
          setUsingFallback(true)
        }
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return
        setUsingFallback(true)
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false)
        }
      })

    return () => controller.abort()
  }, [])

  const visibleReleases = useMemo(() => {
    const filtered = includePrerelease ? releases : releases.filter((r) => !r.prerelease)
    return filtered.length > 0 ? filtered : releases
  }, [includePrerelease, releases])

  const featuredRelease = visibleReleases[0]
  const previousReleases = visibleReleases.slice(1)

  return (
    <div className="relative min-h-dvh bg-[#000000] text-[#f5f5f7]">
      {/* Reading progress hairline */}
      <div aria-hidden="true" className="fixed inset-x-0 top-0 z-50 h-[2px] bg-transparent">
        <motion.div
          style={{ scaleX: scrollYProgress, transformOrigin: '0% 50%' }}
          className="h-full bg-[#ff2d55]"
        />
      </div>

      {/* Atmospheric ambient radial glow */}
      <div
        aria-hidden="true"
        className="pointer-events-none fixed inset-0 bg-[radial-gradient(55%_45%_at_50%_0%,rgba(255,45,85,0.16),transparent_70%)]"
      />

      {/* Sticky Top Navigation */}
      <header className="sticky top-0 z-40 px-[clamp(1rem,3.5vw,4.5rem)] pt-[clamp(0.85rem,1.6vh,1.5rem)] pointer-events-none">
        <nav
          aria-label="Primary"
          className="relative mx-auto flex max-w-[min(91vw,1440px)] items-center justify-between gap-2 sm:gap-4 rounded-full border border-white/12 bg-black/75 px-3.5 sm:px-5 py-2 sm:py-2.5 backdrop-blur-xl shadow-[0_14px_40px_rgba(0,0,0,0.68)] pointer-events-auto"
        >
          <a
            href="./index.html"
            className="inline-flex shrink-0 items-center gap-2 sm:gap-3 rounded-full py-1 pr-1 sm:pr-2 text-[clamp(0.875rem,0.8rem+0.25vw,1.1rem)] font-semibold tracking-tight whitespace-nowrap text-[#f5f5f7] transition-opacity hover:opacity-90"
          >
            <BrandMark />
            <span>BitChord<span className="hidden min-[420px]:inline"> Desktop</span></span>
          </a>

          <ul className="hidden lg:flex items-center gap-8 text-[0.95rem]">
            <li>
              <a href="./index.html" className="font-medium text-white/60 transition-colors hover:text-white">
                {t.navHome}
              </a>
            </li>
            <li>
              <a
                href="./releases.html"
                aria-current="page"
                className="relative py-1 font-semibold text-[#f5f5f7] transition-colors"
              >
                {t.navReleases}
                <span aria-hidden="true" className="pointer-events-none absolute inset-x-0 -bottom-1 h-[2px] rounded-full bg-[#ff2d55]" />
              </a>
            </li>
            <li>
              <a href="./privacy.html" className="font-medium text-white/60 transition-colors hover:text-white">
                {t.navPrivacy}
              </a>
            </li>
            <li>
              <a href="./terms.html" className="font-medium text-white/60 transition-colors hover:text-white">
                {t.navTerms}
              </a>
            </li>
            <li>
              <a
                href={`https://github.com/${REPO_SLUG}`}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 font-medium text-white/60 transition-colors hover:text-white"
              >
                GitHub
                <ArrowUpRight className="h-3.5 w-3.5 opacity-70" aria-hidden="true" />
              </a>
            </li>
          </ul>

          <div className="flex shrink-0 items-center gap-2 sm:gap-3">
            <div
              role="group"
              aria-label="Language"
              className="inline-flex items-center rounded-full border border-white/12 bg-black/50 p-0.5 backdrop-blur-md"
            >
              {(['en', 'id'] as const).map((code) => {
                const active = locale === code
                return (
                  <button
                    key={code}
                    type="button"
                    onClick={() => setLocale(code)}
                    aria-pressed={active}
                    className={`relative min-h-7.5 min-w-8.5 rounded-full px-2.5 text-[0.75rem] font-medium uppercase transition-colors ${
                      active ? 'text-black font-semibold' : 'text-white/65 hover:text-white'
                    }`}
                  >
                    {active && (
                      <motion.span
                        layoutId="releases-locale-pill"
                        aria-hidden="true"
                        transition={{ type: 'spring', stiffness: 480, damping: 36 }}
                        className="absolute inset-0 rounded-full bg-white"
                      />
                    )}
                    <span className="relative z-10">{code}</span>
                  </button>
                )
              })}
            </div>

            <a
              href="./index.html#download"
              className="hidden sm:inline-flex min-h-9 items-center rounded-full bg-[#ff2d55] px-4 py-1.5 text-[0.82rem] font-semibold text-white shadow-[0_8px_22px_rgba(255,45,85,0.34)] transition-colors hover:bg-[#ff476d]"
            >
              {t.navDownload}
            </a>

            <button
              type="button"
              aria-expanded={mobileMenuOpen}
              aria-controls={mobileMenuId}
              aria-label="Toggle navigation menu"
              onClick={() => setMobileMenuOpen((v) => !v)}
              className="lg:hidden grid h-9 w-9 place-items-center rounded-full border border-white/14 bg-white/[0.06] text-white/85 transition-colors hover:bg-white/[0.12]"
            >
              {mobileMenuOpen ? <X className="h-4 w-4" aria-hidden="true" /> : <Menu className="h-4 w-4" aria-hidden="true" />}
            </button>
          </div>
        </nav>

        {/* Mobile navigation sheet */}
        <AnimatePresence>
          {mobileMenuOpen && (
            <motion.div
              id={mobileMenuId}
              initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: -8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -8 }}
              transition={{ duration: 0.2, ease: EASE_OUT }}
              className="pointer-events-auto mx-auto mt-2.5 max-w-[min(91vw,1440px)] rounded-2xl border border-white/14 bg-[#090b12]/95 p-3 backdrop-blur-xl shadow-[0_20px_50px_rgba(0,0,0,0.85)] lg:hidden"
            >
              <ul className="flex flex-col gap-1 text-[0.95rem]">
                <li>
                  <a
                    href="./index.html"
                    className="block rounded-xl px-3.5 py-2 font-medium text-white/75 hover:bg-white/[0.06] hover:text-white"
                  >
                    {t.navHome}
                  </a>
                </li>
                <li>
                  <a
                    href="./releases.html"
                    aria-current="page"
                    className="flex items-center justify-between rounded-xl bg-white/[0.08] px-3.5 py-2 font-semibold text-white"
                  >
                    <span>{t.navReleases}</span>
                    <span className="h-2 w-2 rounded-full bg-[#ff2d55]" aria-hidden="true" />
                  </a>
                </li>
                <li>
                  <a
                    href="./index.html#download"
                    className="block rounded-xl px-3.5 py-2 font-medium text-[#ff8aa2] hover:bg-white/[0.06]"
                  >
                    {t.navDownload}
                  </a>
                </li>
                <li>
                  <a
                    href="./privacy.html"
                    className="block rounded-xl px-3.5 py-2 font-medium text-white/75 hover:bg-white/[0.06] hover:text-white"
                  >
                    {t.navPrivacy}
                  </a>
                </li>
                <li>
                  <a
                    href="./terms.html"
                    className="block rounded-xl px-3.5 py-2 font-medium text-white/75 hover:bg-white/[0.06] hover:text-white"
                  >
                    {t.navTerms}
                  </a>
                </li>
              </ul>
            </motion.div>
          )}
        </AnimatePresence>
      </header>

      {/* Main Content */}
      <main
        id="main-content"
        className="relative z-10 mx-auto max-w-[min(91vw,1440px)] px-[clamp(1.25rem,3.5vw,4.5rem)] pt-[clamp(2.5rem,5vh,4.5rem)] pb-[clamp(3.5rem,7vh,5.5rem)]"
      >
        <div className="mb-8 flex flex-col gap-5 sm:flex-row sm:items-end sm:justify-between">
          <div className="flex flex-col gap-2.5">
            <a
              href="./index.html"
              className="inline-flex w-fit items-center gap-2 text-[0.875rem] font-medium text-white/60 transition-colors hover:text-white"
            >
              <ArrowLeft className="h-4 w-4" aria-hidden="true" />
              <span>{t.backHome}</span>
            </a>
            <h1 className="legal-heading text-[clamp(2.1rem,1.25rem+2.5vw,3.5rem)] font-bold leading-[1.08] tracking-[-0.03em] text-[#f5f5f7]">
              {t.pageHeading}
            </h1>
            <p className="max-w-[60ch] text-[clamp(0.95rem,0.9rem+0.25vw,1.08rem)] text-white/62">
              {t.pageSubtitle}
            </p>
          </div>

          <div
            role="group"
            aria-label="Filter releases"
            className="inline-flex w-fit shrink-0 items-center rounded-full border border-white/12 bg-black/55 p-1 backdrop-blur-md"
          >
            <button
              type="button"
              aria-pressed={!includePrerelease}
              onClick={() => setIncludePrerelease(false)}
              className={`rounded-full px-3.5 py-1.5 text-[0.82rem] font-medium transition-colors ${
                !includePrerelease ? 'bg-[#f5f5f7] font-semibold text-black' : 'text-white/65 hover:text-white'
              }`}
            >
              {t.filterStable}
            </button>
            <button
              type="button"
              aria-pressed={includePrerelease}
              onClick={() => setIncludePrerelease(true)}
              className={`rounded-full px-3.5 py-1.5 text-[0.82rem] font-medium transition-colors ${
                includePrerelease ? 'bg-[#f5f5f7] font-semibold text-black' : 'text-white/65 hover:text-white'
              }`}
            >
              {t.filterAll}
            </button>
          </div>
        </div>

        {/* Status announcement kept outside skeleton container */}
        <p role="status" className="visually-hidden">
          {loading ? t.loadingStatus : usingFallback ? t.fallbackNotice : t.loadedStatus}
        </p>

        {usingFallback && !loading && (
          <div className="mb-6 rounded-2xl border border-amber-400/30 bg-amber-400/10 px-4 py-3 text-[0.88rem] text-amber-100">
            {t.fallbackNotice}
          </div>
        )}

        {/* Release Container with semantic aria-busy skeleton state */}
        <section
          className="releases-skeleton flex flex-col gap-10"
          aria-busy={loading}
          aria-hidden={loading || undefined}
          inert={loading || undefined}
        >
          {featuredRelease ? (
            <FeaturedReleaseCard release={featuredRelease} locale={locale} reducedMotion={reducedMotion} />
          ) : (
            <p className="text-white/60">{t.emptyFilter}</p>
          )}

          {previousReleases.length > 0 && (
            <section aria-labelledby="history-heading" className="flex flex-col gap-4">
              <div className="flex items-center justify-between gap-4">
                <h2 id="history-heading" className="text-[1.4rem] font-bold tracking-[-0.02em] text-[#f5f5f7]">
                  {t.historyHeading}
                </h2>
                <a
                  href={`https://github.com/${REPO_SLUG}/releases`}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1.5 text-[0.88rem] font-medium text-[#ff7a96] transition-colors hover:text-[#ff2d55]"
                >
                  <span>{t.allOnGithub}</span>
                  <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
                </a>
              </div>

              <div className="flex flex-col gap-3">
                {previousReleases.map((rel) => (
                  <HistoryReleaseRow
                    key={rel.id}
                    release={rel}
                    locale={locale}
                    reducedMotion={reducedMotion}
                  />
                ))}
              </div>
            </section>
          )}
        </section>

        {/* Footer */}
        <footer className="mt-[clamp(3.5rem,7vh,5.5rem)] flex flex-col items-start justify-between gap-4 border-t border-white/10 pt-8 text-[0.875rem] text-white/45 sm:flex-row sm:items-center">
          <p>{t.footerCopy}</p>
          <div className="flex flex-wrap items-center gap-5 text-white/70">
            <a href="./index.html" className="transition-colors hover:text-white">
              {t.navHome}
            </a>
            <a href="./releases.html" className="transition-colors hover:text-white">
              {t.navReleases}
            </a>
            <a href="./privacy.html" className="transition-colors hover:text-white">
              {t.navPrivacy}
            </a>
            <a href="./terms.html" className="transition-colors hover:text-white">
              {t.navTerms}
            </a>
            <a
              href={`https://github.com/${REPO_SLUG}`}
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              {t.footerSource}
            </a>
            <a
              href={`https://github.com/${REPO_SLUG}/blob/main/DESKTOP.md`}
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              {t.footerGuide}
            </a>
            <a
              href={DISCORD_INVITE_URL}
              target="_blank"
              rel="noopener noreferrer"
              className="text-[#8ea1ff] transition-colors hover:text-white"
            >
              Discord
            </a>
            <a
              href={KOFI_URL}
              target="_blank"
              rel="noopener noreferrer"
              className="text-[#ff7a96] transition-colors hover:text-[#ff2d55]"
            >
              Ko-fi
            </a>
            <a
              href={TRAKTEER_URL}
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              Trakteer
            </a>
          </div>
        </footer>
      </main>
    </div>
  )
}
