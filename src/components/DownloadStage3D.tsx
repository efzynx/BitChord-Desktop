import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react'
import {
  AnimatePresence,
  motion,
  useMotionTemplate,
  useMotionValue,
  useMotionValueEvent,
  useReducedMotion,
  useScroll,
  useSpring,
  useTransform,
} from 'motion/react'
import { Check, ChevronDown, Copy, Download, ExternalLink, ArrowRight } from 'lucide-react'
import { COPY, FALLBACK_VERSION, LINUX_DISTROS, REPO_SLUG, type Locale } from '../data/showcase'
import {
  FALLBACK_RELEASES,
  classifyReleaseAssets,
  fetchGitHubReleases,
  type ClassifiedAsset,
} from '../data/releases'

export type ReleaseAsset = ClassifiedAsset

interface DownloadStage3DProps {
  locale: Locale
  latestTag: string
  releaseUrl: string
  onReleaseResolved: (tag: string, url: string) => void
}

function detectOS(): 'linux' | 'windows' | 'other' {
  const ua = (navigator.userAgent || '').toLowerCase()
  if (ua.includes('windows')) return 'windows'
  if (ua.includes('linux')) return 'linux'
  return 'other'
}

const FALLBACK_CLASSIFIED = classifyReleaseAssets(FALLBACK_RELEASES[0].assets)
const FALLBACK_WIN_ASSETS: ReleaseAsset[] = FALLBACK_CLASSIFIED.windows
const FALLBACK_LINUX_ASSETS: ReleaseAsset[] = FALLBACK_CLASSIFIED.linux

const EASE_OUT = [0.16, 1, 0.3, 1] as const

/**
 * Interactive platform card that transitions smoothly in scale, elevation, and
 * pointer-following light sheen while staying flat in 2D hit-testing space
 * so every tab, copy trigger, accordion, and download link registers clicks cleanly.
 */
function PlatformDeckCard({
  children,
  focused,
  reducedMotion,
  onFocusRequest,
}: {
  children: React.ReactNode
  focused: boolean
  reducedMotion: boolean
  onFocusRequest: () => void
}) {
  const cardRef = useRef<HTMLDivElement>(null)
  const glowX = useMotionValue(50)
  const glowY = useMotionValue(50)
  const sheen = useMotionTemplate`radial-gradient(520px circle at ${glowX}% ${glowY}%, rgba(255,45,85,0.16), transparent 68%)`

  return (
    <motion.div
      ref={cardRef}
      onPointerEnter={(e) => {
        if (e.pointerType === 'mouse') onFocusRequest()
      }}
      onPointerMove={(e) => {
        if (reducedMotion || e.pointerType !== 'mouse' || !cardRef.current) return
        const rect = cardRef.current.getBoundingClientRect()
        glowX.set(((e.clientX - rect.left) / rect.width) * 100)
        glowY.set(((e.clientY - rect.top) / rect.height) * 100)
      }}
      onPointerLeave={() => {
        glowX.set(50)
        glowY.set(50)
      }}
      initial={reducedMotion ? false : { opacity: 0, y: 24 }}
      whileInView={{ opacity: 1, y: 0 }}
      viewport={{ once: true, amount: 0.15 }}
      animate={
        reducedMotion
          ? { opacity: focused ? 1 : 0.85 }
          : {
              y: focused ? -4 : 6,
              scale: focused ? 1 : 0.975,
              opacity: focused ? 1 : 0.78,
            }
      }
      transition={{ duration: 0.36, ease: EASE_OUT }}
      className={`relative flex min-w-0 flex-col gap-5 rounded-3xl border p-[clamp(1.25rem,1.8vw,2.25rem)] transition-colors duration-300 ${
        focused
          ? 'border-[#ff2d55]/45 bg-[#090b12]/92 shadow-[0_32px_84px_rgba(0,0,0,0.78)]'
          : 'border-white/10 bg-[#06070c]/80 shadow-[0_18px_48px_rgba(0,0,0,0.52)]'
      }`}
    >
      {!reducedMotion && (
        <motion.div
          aria-hidden="true"
          style={{ background: sheen }}
          className={`pointer-events-none absolute inset-0 rounded-3xl transition-opacity duration-300 ${
            focused ? 'opacity-100' : 'opacity-0'
          }`}
        />
      )}
      <div className="relative z-10 flex min-w-0 flex-col gap-5">{children}</div>
    </motion.div>
  )
}

export function DownloadStage3D({ locale, latestTag, releaseUrl, onReleaseResolved }: DownloadStage3DProps) {
  const trackRef = useRef<HTMLElement>(null)
  const reducedMotion = !!useReducedMotion()
  const t = COPY[locale]
  const detectedOs = useMemo(() => detectOS(), [])

  const [focusedOs, setFocusedOs] = useState<'linux' | 'windows'>(() =>
    detectedOs === 'windows' ? 'windows' : 'linux'
  )
  const [manualOverride, setManualOverride] = useState(false)
  const [activeDistro, setActiveDistro] = useState<'apt' | 'dnf' | 'aur' | 'portable'>('apt')
  const [copied, setCopied] = useState(false)
  const [manualOpen, setManualOpen] = useState<'linux' | 'windows' | null>(null)
  const [winAssets, setWinAssets] = useState<ReleaseAsset[]>(FALLBACK_WIN_ASSETS)
  const [linuxAssets, setLinuxAssets] = useState<ReleaseAsset[]>(FALLBACK_LINUX_ASSETS)

  const tabRefs = useRef<Array<HTMLButtonElement | null>>([])
  const panelId = useId()

  const { scrollYProgress } = useScroll({
    target: trackRef,
    offset: ['start start', 'end end'],
  })

  useMotionValueEvent(scrollYProgress, 'change', (v) => {
    if (manualOverride) return
    const next = v >= 0.45 ? 'windows' : 'linux'
    if (next !== focusedOs) {
      setFocusedOs(next)
    }
  })

  const pivotTo = useCallback(
    (targetOs: 'linux' | 'windows') => {
      setManualOverride(true)
      setFocusedOs(targetOs)
      window.setTimeout(() => setManualOverride(false), 1200)
      if (!trackRef.current) return
      const rect = trackRef.current.getBoundingClientRect()
      const startY = window.scrollY + rect.top
      const span = Math.max(1, trackRef.current.offsetHeight - window.innerHeight)
      const ratio = targetOs === 'linux' ? 0.08 : 0.72
      window.scrollTo({
        top: startY + span * ratio,
        behavior: reducedMotion ? 'auto' : 'smooth',
      })
    },
    [reducedMotion]
  )

  useEffect(() => {
    const controller = new AbortController()
    fetchGitHubReleases(controller.signal)
      .then((releases) => {
        const stable = releases.find((r) => !r.prerelease && r.assets?.length)
        if (!stable) return
        onReleaseResolved(
          stable.tag_name || FALLBACK_VERSION,
          stable.html_url || `https://github.com/${REPO_SLUG}/releases/tag/${FALLBACK_VERSION}`
        )
        const grouped = classifyReleaseAssets(stable.assets)
        if (grouped.windows.length) setWinAssets(grouped.windows)
        if (grouped.linux.length) setLinuxAssets(grouped.linux)
      })
      .catch(() => {
        // Fallback release catalog remains valid when offline
      })
    return () => {
      controller.abort()
    }
  }, [onReleaseResolved])

  const selectedDistro = LINUX_DISTROS.find((d) => d.id === activeDistro) || LINUX_DISTROS[0]

  const copyCommand = async () => {
    if (!selectedDistro.command) return
    try {
      await navigator.clipboard.writeText(selectedDistro.command)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1800)
    } catch {
      // Ignore clipboard failure
    }
  }

  const ambientX = useTransform(scrollYProgress, [0, 1], ['28%', '72%'])
  const smoothAmbientX = useSpring(ambientX, { stiffness: 120, damping: 24 })
  const stageAura = useMotionTemplate`radial-gradient(48% 54% at ${smoothAmbientX} 54%, rgba(255,45,85,0.18), transparent 72%)`

  return (
    <section
      id="download"
      ref={trackRef}
      aria-labelledby="download-heading"
      className="relative scroll-mt-[clamp(4.5rem,9vh,6.5rem)] border-t border-white/10 bg-[#040508] lg:h-[170vh]"
    >
      <div className="relative flex flex-col justify-center overflow-x-clip px-[clamp(1.25rem,3.5vw,4.5rem)] py-[clamp(4rem,8vh,6.5rem)] lg:sticky lg:top-0 lg:min-h-dvh lg:py-[clamp(4.75rem,8vh,6rem)]">
        {/* Scroll-following ambient aura */}
        {!reducedMotion && (
          <motion.div aria-hidden="true" style={{ background: stageAura }} className="pointer-events-none absolute inset-0" />
        )}

        <div className="relative z-10 mx-auto flex w-full max-w-[min(91vw,1920px)] flex-col gap-[clamp(1.75rem,3.2vh,3rem)]">
          {/* Chapter Header + Platform Pivot Switch */}
          <div className="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
            <div>
              <h2
                id="download-heading"
                className="text-[clamp(2rem,3.2vw,3.6rem)] font-bold tracking-[-0.03em] text-[#f5f5f7]"
              >
                {t.installHeading}
              </h2>
              <p className="mt-1.5 text-[clamp(14.5px,1vw,17.5px)] text-white/65">
                {t.installSub.replace('{ver}', latestTag)}
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-4">
              {/* Desktop Platform Focus Switch */}
              <div
                role="group"
                aria-label="Focus installer platform"
                className="hidden lg:inline-flex items-center rounded-full border border-white/12 bg-black/50 p-1 backdrop-blur-md"
              >
                {(['linux', 'windows'] as const).map((os) => {
                  const selected = focusedOs === os
                  return (
                    <button
                      key={os}
                      type="button"
                      onClick={() => pivotTo(os)}
                      aria-pressed={selected}
                      className={`relative min-h-9 rounded-full px-4 text-[13.5px] font-medium transition-colors ${
                        selected ? 'text-black font-semibold' : 'text-white/65 hover:text-white'
                      }`}
                    >
                      {selected && (
                        <motion.span
                          layoutId="install-os-pill"
                          aria-hidden="true"
                          transition={{ type: 'spring', stiffness: 460, damping: 34 }}
                          className="absolute inset-0 rounded-full bg-[#f5f5f7]"
                        />
                      )}
                      <span className="relative z-10 capitalize">{os}</span>
                    </button>
                  )
                })}
              </div>

              <div className="flex flex-wrap items-center gap-4">
                <a
                  href="./releases.html"
                  className="inline-flex items-center gap-1.5 text-[clamp(13.5px,0.95vw,16px)] font-medium text-[#ff7a96] transition-colors hover:text-[#ff2d55]"
                >
                  <span>{t.allReleases}</span>
                  <ArrowRight className="h-4 w-4" aria-hidden="true" />
                </a>
                <a
                  href={releaseUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  aria-label={`GitHub Release ${latestTag}`}
                  className="inline-flex items-center gap-1 text-[clamp(13px,0.88vw,15px)] font-medium text-white/55 transition-colors hover:text-white"
                >
                  <span>GitHub</span>
                  <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
                </a>
              </div>
            </div>
          </div>

          {/* Interactive Scrollytelling Dual Deck */}
          <div className="grid items-start gap-[clamp(1.5rem,3vw,3.5rem)] lg:grid-cols-2">
            {/* Linux Deck */}
            <PlatformDeckCard
              focused={focusedOs === 'linux'}
              reducedMotion={reducedMotion}
              onFocusRequest={() => setFocusedOs('linux')}
            >
              <div className="flex items-center justify-between">
                <h3 className="text-[clamp(1.35rem,1.65vw,1.9rem)] font-bold text-[#f5f5f7]">{t.linuxHeading}</h3>
                {detectedOs === 'linux' && (
                  <span className="rounded-full border border-[#ff2d55]/40 bg-[#ff2d55]/15 px-3 py-1 text-[12px] font-semibold text-[#ff829c]">
                    {t.detectedBadge}
                  </span>
                )}
              </div>

              <div
                role="tablist"
                aria-label="Linux distribution installer"
                className="flex flex-nowrap gap-[clamp(1.1rem,1.8vw,2rem)] overflow-x-auto overflow-y-hidden border-b border-white/10"
              >
                {LINUX_DISTROS.map((d, idx) => {
                  const selected = d.id === activeDistro
                  return (
                    <button
                      key={d.id}
                      ref={(el) => {
                        tabRefs.current[idx] = el
                      }}
                      id={`tab-${d.id}`}
                      type="button"
                      role="tab"
                      aria-selected={selected}
                      tabIndex={selected ? 0 : -1}
                      onClick={() => {
                        setActiveDistro(d.id)
                        setCopied(false)
                      }}
                      onKeyDown={(e) => {
                        if (e.key === 'ArrowRight') {
                          const next = LINUX_DISTROS[(idx + 1) % LINUX_DISTROS.length]
                          setActiveDistro(next.id)
                          tabRefs.current[(idx + 1) % LINUX_DISTROS.length]?.focus()
                        } else if (e.key === 'ArrowLeft') {
                          const prevIdx = (idx - 1 + LINUX_DISTROS.length) % LINUX_DISTROS.length
                          setActiveDistro(LINUX_DISTROS[prevIdx].id)
                          tabRefs.current[prevIdx]?.focus()
                        }
                      }}
                      className={`distro-tab relative shrink-0 pb-2.5 text-[clamp(13px,0.92vw,16px)] transition-colors ${
                        selected ? 'font-semibold text-[#ff2d55]' : 'font-medium text-white/55 hover:text-white'
                      }`}
                    >
                      {d.label}
                      {selected && (
                        <motion.span
                          layoutId="distro-active-underline"
                          aria-hidden="true"
                          transition={{ type: 'spring', stiffness: 460, damping: 34 }}
                          className="pointer-events-none absolute inset-x-0 bottom-0 h-[2px] rounded-full bg-[#ff2d55]"
                        />
                      )}
                    </button>
                  )
                })}
              </div>

              <div role="tabpanel" id={panelId} aria-labelledby={`tab-${activeDistro}`} tabIndex={0} className="min-w-0">
                <AnimatePresence mode="wait" initial={false}>
                  {selectedDistro.command ? (
                    <motion.div
                      key={selectedDistro.id}
                      initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 8 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -6 }}
                      transition={{ duration: reducedMotion ? 0.12 : 0.2, ease: EASE_OUT }}
                      className="rounded-2xl border border-white/10 bg-[#05060b] p-[clamp(1rem,1.4vw,1.5rem)]"
                    >
                      <div className="mb-3 flex items-center justify-between gap-2">
                        <span className="text-[clamp(11.5px,0.82vw,13.5px)] font-medium text-white/52">{selectedDistro.title}</span>
                        <motion.button
                          type="button"
                          whileTap={{ scale: 0.94 }}
                          onClick={copyCommand}
                          className="inline-flex min-h-8 items-center gap-1.5 rounded-full px-3 py-1 text-[12.5px] font-semibold text-[#ff7a96] transition-colors hover:bg-white/[0.06] hover:text-[#ff2d55]"
                        >
                          {copied ? <Check className="h-3.5 w-3.5 text-[#30d158]" aria-hidden="true" /> : <Copy className="h-3.5 w-3.5" aria-hidden="true" />}
                          <span aria-live="polite">{copied ? t.copiedBtn : t.copyBtn}</span>
                        </motion.button>
                      </div>
                      <pre className="overflow-x-auto font-[var(--font-mono)] text-[clamp(11.5px,0.85vw,14px)] leading-[1.68] text-[#e5e7ef]">
                        <code>{selectedDistro.command}</code>
                      </pre>
                    </motion.div>
                  ) : (
                    <motion.div
                      key="portable-list"
                      initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 8 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -6 }}
                      transition={{ duration: reducedMotion ? 0.12 : 0.2, ease: EASE_OUT }}
                      className="flex flex-col gap-2.5"
                    >
                      {linuxAssets.map((asset) => (
                        <motion.a
                          key={asset.name}
                          href={asset.url}
                          whileHover={reducedMotion ? undefined : { y: -2 }}
                          whileTap={reducedMotion ? undefined : { scale: 0.985 }}
                          className="flex items-center justify-between gap-3 rounded-2xl border border-white/10 bg-white/[0.04] px-4 py-3 transition-colors hover:border-white/22 hover:bg-white/[0.07]"
                        >
                          <div className="min-w-0">
                            <div className="truncate text-[clamp(13px,0.9vw,15.5px)] font-semibold text-[#f5f5f7]">
                              {asset.name}
                            </div>
                            <div className="text-[12px] text-white/50">{asset.sizeLabel}</div>
                          </div>
                          <span className="inline-flex shrink-0 items-center gap-1.5 text-[13px] font-medium text-[#ff7a96]">
                            {asset.tag}
                            <Download className="h-3.5 w-3.5" aria-hidden="true" />
                          </span>
                        </motion.a>
                      ))}
                      <p className="pt-1 text-[12.5px] text-white/48">{t.portableNote}</p>
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>
            </PlatformDeckCard>

            {/* Windows Deck */}
            <PlatformDeckCard
              focused={focusedOs === 'windows'}
              reducedMotion={reducedMotion}
              onFocusRequest={() => setFocusedOs('windows')}
            >
              <div className="flex items-center justify-between">
                <h3 className="text-[clamp(1.35rem,1.65vw,1.9rem)] font-bold text-[#f5f5f7]">{t.windowsHeading}</h3>
                {detectedOs === 'windows' && (
                  <span className="rounded-full border border-[#ff2d55]/40 bg-[#ff2d55]/15 px-3 py-1 text-[12px] font-semibold text-[#ff829c]">
                    {t.detectedBadge}
                  </span>
                )}
              </div>

              <div className="flex flex-col gap-3">
                {winAssets.map((asset, idx) => (
                  <motion.a
                    key={asset.name}
                    href={asset.url}
                    whileHover={reducedMotion ? undefined : { y: -2.5 }}
                    whileTap={reducedMotion ? undefined : { scale: 0.985 }}
                    className="flex items-center justify-between gap-4 rounded-2xl border border-white/10 bg-white/[0.04] px-[clamp(1rem,1.4vw,1.5rem)] py-[clamp(0.8rem,1vw,1.15rem)] transition-colors hover:border-white/22 hover:bg-white/[0.07]"
                  >
                    <div className="min-w-0">
                      <div className="truncate text-[clamp(13.5px,0.98vw,16.5px)] font-semibold text-[#f5f5f7]">
                        {asset.name}
                      </div>
                      <div className="text-[clamp(12px,0.82vw,14px)] text-white/50">{asset.sizeLabel}</div>
                    </div>
                    <span
                      className={`inline-flex shrink-0 items-center gap-1.5 text-[13px] font-semibold ${
                        idx === 0 ? 'text-[#ff2d55]' : 'text-white/75'
                      }`}
                    >
                      {asset.tag}
                      <Download className="h-3.5 w-3.5" aria-hidden="true" />
                    </span>
                  </motion.a>
                ))}
              </div>

              <div className="pt-1">
                <h4 className="mb-2.5 text-[12.5px] font-semibold text-white/60">{t.manualHeading}</h4>
                <div className="flex flex-col gap-2">
                  <div>
                    <button
                      type="button"
                      aria-expanded={manualOpen === 'linux'}
                      onClick={() => setManualOpen(manualOpen === 'linux' ? null : 'linux')}
                      className="flex w-full items-center justify-between rounded-xl border border-white/10 bg-white/[0.03] px-4 py-2.5 text-left text-[13px] font-medium text-white/85 transition-colors hover:border-white/20"
                    >
                      <span>Linux (.deb / .rpm / .pkg.tar.zst / AppImage)</span>
                      <motion.span
                        animate={{ rotate: manualOpen === 'linux' ? 180 : 0 }}
                        transition={{ type: 'spring', stiffness: 360, damping: 28 }}
                        className="inline-flex text-white/55"
                      >
                        <ChevronDown className="h-4 w-4" aria-hidden="true" />
                      </motion.span>
                    </button>
                    <AnimatePresence initial={false}>
                      {manualOpen === 'linux' && (
                        <motion.div
                          key="manual-linux"
                          initial={reducedMotion ? { opacity: 1, height: 'auto' } : { opacity: 0, height: 0 }}
                          animate={{ opacity: 1, height: 'auto' }}
                          exit={reducedMotion ? { opacity: 0, height: 0 } : { opacity: 0, height: 0 }}
                          transition={{ duration: reducedMotion ? 0.1 : 0.25, ease: EASE_OUT }}
                          className="overflow-hidden"
                        >
                          <pre className="mt-2 overflow-x-auto rounded-xl border border-white/10 bg-[#05060b] p-3.5 font-[var(--font-mono)] text-[12px] leading-[1.6] text-white/80">
                            <code>{`sudo apt install ./bitchord_*.deb\nsudo dnf install ./bitchord-*.rpm\nsudo pacman -U bitchord-*-x86_64.pkg.tar.zst\nchmod +x BitChord-*-x86_64.AppImage && ./BitChord-*-x86_64.AppImage`}</code>
                          </pre>
                        </motion.div>
                      )}
                    </AnimatePresence>
                  </div>

                  <div>
                    <button
                      type="button"
                      aria-expanded={manualOpen === 'windows'}
                      onClick={() => setManualOpen(manualOpen === 'windows' ? null : 'windows')}
                      className="flex w-full items-center justify-between rounded-xl border border-white/10 bg-white/[0.03] px-4 py-2.5 text-left text-[13px] font-medium text-white/85 transition-colors hover:border-white/20"
                    >
                      <span>Windows (.exe / .msi / BitChord.vbs)</span>
                      <motion.span
                        animate={{ rotate: manualOpen === 'windows' ? 180 : 0 }}
                        transition={{ type: 'spring', stiffness: 360, damping: 28 }}
                        className="inline-flex text-white/55"
                      >
                        <ChevronDown className="h-4 w-4" aria-hidden="true" />
                      </motion.span>
                    </button>
                    <AnimatePresence initial={false}>
                      {manualOpen === 'windows' && (
                        <motion.div
                          key="manual-windows"
                          initial={reducedMotion ? { opacity: 1, height: 'auto' } : { opacity: 0, height: 0 }}
                          animate={{ opacity: 1, height: 'auto' }}
                          exit={reducedMotion ? { opacity: 0, height: 0 } : { opacity: 0, height: 0 }}
                          transition={{ duration: reducedMotion ? 0.1 : 0.25, ease: EASE_OUT }}
                          className="overflow-hidden"
                        >
                          <div className="mt-2 rounded-xl border border-white/10 bg-[#05060b] p-3.5 text-[12.5px] leading-[1.6] text-white/75">
                            {locale === 'id' ? (
                              <>
                                Jalankan <code>BitChord-{latestTag.replace(/^v/i, '')}.exe</code> atau paket{' '}
                                <code>.msi</code> untuk pintasan Start Menu dan pembaruan otomatis. Untuk versi
                                Portable ZIP, ekstrak lalu buka <code>BitChord.vbs</code>.
                              </>
                            ) : (
                              <>
                                Run <code>BitChord-{latestTag.replace(/^v/i, '')}.exe</code> or <code>.msi</code> for
                                Start Menu shortcuts and automatic updates. For the Portable ZIP, extract and launch{' '}
                                <code>BitChord.vbs</code>.
                              </>
                            )}
                          </div>
                        </motion.div>
                      )}
                    </AnimatePresence>
                  </div>
                </div>
              </div>
            </PlatformDeckCard>
          </div>
        </div>
      </div>
    </section>
  )
}
