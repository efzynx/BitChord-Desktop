import { Fragment, useId, useState } from 'react'
import { AnimatePresence, motion, useReducedMotion } from 'motion/react'
import { ArrowUpRight, Menu, X } from 'lucide-react'
import { BrandMark } from './BrandMark'
import { COPY, type Locale } from '../data/showcase'

interface NavbarProps {
  locale: Locale
  onLocaleChange: (next: Locale) => void
  activeNav: 'showcase' | 'download' | 'about' | 'support'
  hasScrolled: boolean
  latestTag: string
}

const EASE_OUT = [0.16, 1, 0.3, 1] as const

export function Navbar({ locale, onLocaleChange, activeNav, hasScrolled, latestTag }: NavbarProps) {
  const t = COPY[locale]
  const reducedMotion = !!useReducedMotion()
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)
  const mobileMenuId = useId()

  const sectionItems = [
    { id: 'showcase' as const, href: '#top', label: t.navShowcase },
    { id: 'download' as const, href: '#download', label: t.navDownload },
    { id: 'about' as const, href: '#about', label: t.navAbout },
    { id: 'support' as const, href: '#support', label: t.navCommunity },
  ]

  const glassHeader = hasScrolled && activeNav !== 'showcase'

  return (
    <header className="fixed inset-x-0 top-0 z-40 px-[clamp(1rem,3.5vw,4.5rem)] pt-[clamp(0.85rem,1.6vh,1.75rem)] pointer-events-none">
      <nav
        aria-label="Primary"
        className={`mx-auto flex max-w-[min(91vw,1920px)] items-center justify-between gap-2 sm:gap-4 pointer-events-auto transition-all duration-300 ${
          glassHeader
            ? 'rounded-full border border-white/12 bg-black/75 px-3.5 sm:px-5 py-2 sm:py-2.5 backdrop-blur-xl shadow-[0_14px_40px_rgba(0,0,0,0.68)]'
            : 'border border-transparent bg-transparent px-0 py-1'
        }`}
      >
        <a
          href="#top"
          className="inline-flex shrink-0 items-center gap-2 sm:gap-3 rounded-full py-1 pr-1 sm:pr-2 text-[clamp(13.5px,1.05vw,18px)] font-semibold tracking-tight whitespace-nowrap text-[#f5f5f7] transition-opacity hover:opacity-90"
        >
          <BrandMark />
          <span>
            BitChord<span className="hidden min-[420px]:inline"> Desktop</span>
          </span>
        </a>

        <ul className="hidden lg:flex items-center gap-[clamp(1.25rem,2.2vw,2.75rem)] text-[clamp(14px,0.95vw,17px)]">
          {sectionItems.map((item, idx) => {
            const isCurrent = activeNav === item.id
            const showReleasesRightAfterDownload = idx === 1
            return (
              <Fragment key={item.id}>
                <li>
                  <a
                    href={item.href}
                    aria-current={isCurrent ? 'location' : undefined}
                    className={`relative py-1 transition-colors ${
                      isCurrent ? 'font-semibold text-[#f5f5f7]' : 'font-medium text-white/60 hover:text-white'
                    }`}
                  >
                    {item.label}
                    {isCurrent && (
                      <motion.span
                        layoutId="nav-active-bar"
                        aria-hidden="true"
                        transition={{ type: 'spring', stiffness: 420, damping: 34 }}
                        className="pointer-events-none absolute inset-x-0 -bottom-1 h-[2px] rounded-full bg-[#ff2d55]"
                      />
                    )}
                  </a>
                </li>
                {showReleasesRightAfterDownload && (
                  <li>
                    <a
                      href="./releases.html"
                      className="inline-flex items-center gap-1.5 py-1 font-medium text-white/75 transition-colors hover:text-white"
                    >
                      <span>{t.navReleases}</span>
                      <span className="tabular-nums rounded-full border border-[#ff2d55]/35 bg-[#ff2d55]/14 px-2 py-0.5 text-[11px] font-semibold text-[#ff8aa2]">
                        {latestTag}
                      </span>
                    </a>
                  </li>
                )}
              </Fragment>
            )
          })}
          <li>
            <a
              href="https://github.com/efzynx/BitChord-Desktop/blob/main/DESKTOP.md"
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1 py-1 font-medium text-white/60 transition-colors hover:text-white"
            >
              {t.navGuide}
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
                  onClick={() => onLocaleChange(code)}
                  aria-pressed={active}
                  className={`relative min-h-7.5 min-w-8.5 rounded-full px-2.5 text-[clamp(11.5px,0.8vw,14px)] font-medium uppercase transition-colors ${
                    active ? 'text-black font-semibold' : 'text-white/65 hover:text-white'
                  }`}
                >
                  {active && (
                    <motion.span
                      layoutId="locale-pill"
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

          <motion.a
            href="#download"
            whileHover={{ y: -2 }}
            whileTap={{ scale: 0.96 }}
            transition={{ type: 'spring', stiffness: 450, damping: 28 }}
            aria-label={`${t.ctaDownload} ${latestTag}`}
            className="inline-flex min-h-[clamp(34px,2.5vw,44px)] items-center rounded-full bg-[#ff2d55] px-3.5 sm:px-[clamp(1rem,1.25vw,1.5rem)] py-1.5 text-[clamp(12.5px,0.9vw,16px)] font-semibold text-white shadow-[0_8px_22px_rgba(255,45,85,0.34)] transition-colors hover:bg-[#ff476d]"
          >
            {t.ctaDownload}
          </motion.a>

          <button
            type="button"
            aria-expanded={mobileMenuOpen}
            aria-controls={mobileMenuId}
            aria-label="Toggle navigation menu"
            onClick={() => setMobileMenuOpen((v) => !v)}
            className="lg:hidden grid h-8.5 w-8.5 place-items-center rounded-full border border-white/14 bg-black/60 text-white/85 backdrop-blur-md transition-colors hover:bg-white/[0.12]"
          >
            {mobileMenuOpen ? <X className="h-4 w-4" aria-hidden="true" /> : <Menu className="h-4 w-4" aria-hidden="true" />}
          </button>
        </div>
      </nav>

      {/* Mobile Navigation Drawer */}
      <AnimatePresence>
        {mobileMenuOpen && (
          <motion.div
            id={mobileMenuId}
            initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: -8 }}
            animate={{ opacity: 1, y: 0 }}
            exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -8 }}
            transition={{ duration: 0.2, ease: EASE_OUT }}
            className="pointer-events-auto mx-auto mt-2.5 max-w-[min(91vw,1920px)] rounded-2xl border border-white/14 bg-[#090b12]/95 p-3 backdrop-blur-xl shadow-[0_20px_50px_rgba(0,0,0,0.85)] lg:hidden"
          >
            <ul className="flex flex-col gap-1 text-[0.95rem]">
              {sectionItems.map((item) => (
                <li key={item.id}>
                  <a
                    href={item.href}
                    onClick={() => setMobileMenuOpen(false)}
                    className={`block rounded-xl px-3.5 py-2 transition-colors ${
                      activeNav === item.id
                        ? 'bg-white/[0.08] font-semibold text-white'
                        : 'font-medium text-white/75 hover:bg-white/[0.06] hover:text-white'
                    }`}
                  >
                    {item.label}
                  </a>
                </li>
              ))}
              <li>
                <a
                  href="./releases.html"
                  className="flex items-center justify-between rounded-xl px-3.5 py-2 font-medium text-white/85 hover:bg-white/[0.06] hover:text-white"
                >
                  <span>{t.navReleases}</span>
                  <span className="tabular-nums rounded-full border border-[#ff2d55]/40 bg-[#ff2d55]/15 px-2.5 py-0.5 text-[11.5px] font-semibold text-[#ff8aa2]">
                    {latestTag}
                  </span>
                </a>
              </li>
              <li>
                <a
                  href="https://github.com/efzynx/BitChord-Desktop/blob/main/DESKTOP.md"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex items-center justify-between rounded-xl px-3.5 py-2 font-medium text-white/75 hover:bg-white/[0.06] hover:text-white"
                >
                  <span>{t.navGuide}</span>
                  <ArrowUpRight className="h-3.5 w-3.5 opacity-70" aria-hidden="true" />
                </a>
              </li>
            </ul>
          </motion.div>
        )}
      </AnimatePresence>
    </header>
  )
}
