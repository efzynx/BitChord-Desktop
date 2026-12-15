import { useEffect, useId, useRef, useState } from 'react'
import { AnimatePresence, motion, useMotionTemplate, useMotionValue, useReducedMotion, useScroll } from 'motion/react'
import { ArrowLeft, ArrowUpRight, ExternalLink, Menu, X } from 'lucide-react'
import { BrandMark } from './BrandMark'
import { DISCORD_INVITE_URL, KOFI_URL, REPO_SLUG, TRAKTEER_URL, type Locale } from '../data/showcase'
import { LEGAL_CONTENT, LEGAL_NAV_COPY, type LegalPageKind, type LegalSection } from '../data/legal'

const EASE_OUT = [0.16, 1, 0.3, 1] as const

function LegalArticleCard({
  section,
  index,
  reducedMotion,
  locale,
}: {
  section: LegalSection
  index: number
  reducedMotion: boolean
  locale: Locale
}) {
  const cardRef = useRef<HTMLElement>(null)
  const glowX = useMotionValue(50)
  const glowY = useMotionValue(50)
  const spotlight = useMotionTemplate`radial-gradient(460px circle at ${glowX}% ${glowY}%, rgba(255,45,85,0.12), transparent 68%)`

  return (
    <motion.article
      ref={cardRef}
      id={section.id}
      initial={reducedMotion ? false : { opacity: 0, y: 20 }}
      whileInView={{ opacity: 1, y: 0 }}
      viewport={{ once: true, amount: 0.15 }}
      transition={{ duration: 0.42, delay: reducedMotion ? 0 : Math.min(index * 0.04, 0.16), ease: EASE_OUT }}
      onPointerMove={(e) => {
        if (reducedMotion || e.pointerType !== 'mouse' || !cardRef.current) return
        const rect = cardRef.current.getBoundingClientRect()
        glowX.set(((e.clientX - rect.left) / rect.width) * 100)
        glowY.set(((e.clientY - rect.top) / rect.height) * 100)
      }}
      className="legal-prose relative scroll-mt-28 rounded-3xl border border-white/10 bg-[#090b12]/85 p-[clamp(1.35rem,2.4vw,2.25rem)] backdrop-blur-xl transition-colors hover:border-white/20"
    >
      {!reducedMotion && (
        <motion.div
          aria-hidden="true"
          style={{ background: spotlight }}
          className="pointer-events-none absolute inset-0 rounded-3xl opacity-80"
        />
      )}

      <div className="relative z-10 flex flex-col gap-4 max-w-[65ch]">
        <h2 className="legal-heading text-[clamp(1.15rem,0.95rem+0.55vw,1.5rem)] font-bold tracking-[-0.02em] text-[#f5f5f7]">
          {section.title}
        </h2>

        {section.hasGooglePolicyLink && (
          <p className="text-[clamp(0.95rem,0.9rem+0.2vw,1.05rem)] leading-[1.68] text-white/76">
            {locale === 'id' ? (
              <>
                Penggunaan dan pengiriman informasi dari Google API ke aplikasi lain oleh BitChord Desktop mematuhi{' '}
                <a
                  href="https://developers.google.com/terms/api-services-user-data-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#ff7a96] underline decoration-[#ff2d55]/50 underline-offset-4 hover:text-[#ff2d55]"
                >
                  Google API Services User Data Policy
                </a>
                , termasuk persyaratan <em>Limited Use</em>.
              </>
            ) : (
              <>
                BitChord Desktop&apos;s use and transfer to any other app of information received from Google APIs will adhere to the{' '}
                <a
                  href="https://developers.google.com/terms/api-services-user-data-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#ff7a96] underline decoration-[#ff2d55]/50 underline-offset-4 hover:text-[#ff2d55]"
                >
                  Google API Services User Data Policy
                </a>
                , including the <em>Limited Use</em> requirements.
              </>
            )}
          </p>
        )}

        {section.paragraphs?.map((p, pIdx) => (
          <p key={pIdx} className="text-[clamp(0.95rem,0.9rem+0.2vw,1.05rem)] leading-[1.68] text-white/76">
            {p}
          </p>
        ))}

        {section.hasLicenseLink && (
          <p className="text-[clamp(0.95rem,0.9rem+0.2vw,1.05rem)] leading-[1.68] text-white/76">
            <a
              href={`https://github.com/${REPO_SLUG}/blob/main/LICENSE`}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1.5 text-[#ff7a96] underline decoration-[#ff2d55]/50 underline-offset-4 hover:text-[#ff2d55]"
            >
              <span>{locale === 'id' ? 'Baca teks penuh lisensi GPLv3' : 'Read full GPLv3 License on GitHub'}</span>
              <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
            </a>
          </p>
        )}

        {section.bullets && (
          <ul className="flex flex-col gap-3 pl-5 list-disc text-[clamp(0.94rem,0.89rem+0.18vw,1.03rem)] leading-[1.68] text-white/74">
            {section.bullets.map((item, bIdx) => (
              <li key={bIdx}>
                {item.codePrefix && (
                  <>
                    <code className="rounded-md border border-white/12 bg-black/60 px-2 py-0.5 font-[var(--font-mono)] text-[0.86em] text-[#ff91a9]">
                      {item.codePrefix}
                    </code>
                    {' — '}
                  </>
                )}
                <span>{item.text}</span>
              </li>
            ))}
          </ul>
        )}

        {section.hasContactLinks && (
          <div className="flex flex-wrap gap-3 pt-1">
            <a
              href="mailto:me@efzyn.my.id"
              className="inline-flex items-center gap-1.5 rounded-full border border-[#ff2d55]/40 bg-[#ff2d55]/15 px-4 py-2 text-[0.875rem] font-semibold text-[#ff91a9] transition-colors hover:bg-[#ff2d55]/25 hover:text-white"
            >
              <span>me@efzyn.my.id</span>
            </a>
            <a
              href={`https://github.com/${REPO_SLUG}/issues`}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1.5 rounded-full border border-white/12 bg-white/[0.05] px-4 py-2 text-[0.875rem] font-semibold text-white/85 transition-colors hover:border-white/25 hover:text-white"
            >
              <span>GitHub Issues</span>
              <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
            </a>
          </div>
        )}
      </div>
    </motion.article>
  )
}

export function LegalPage({ page }: { page: LegalPageKind }) {
  const reducedMotion = !!useReducedMotion()
  const [locale, setLocale] = useState<Locale>(() => {
    const saved = window.localStorage.getItem('bitchord-site-locale') || window.localStorage.getItem('bitchord_lang')
    if (saved === 'en' || saved === 'id') return saved
    return navigator.language.toLowerCase().startsWith('id') ? 'id' : 'en'
  })

  const content = LEGAL_CONTENT[page][locale]
  const navCopy = LEGAL_NAV_COPY[locale]
  const [activeSectionId, setActiveSectionId] = useState<string>(content.sections[0].id)
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)
  const mobileMenuId = useId()
  const { scrollYProgress } = useScroll()

  useEffect(() => {
    document.title = content.docTitle
    document.documentElement.lang = locale
    window.localStorage.setItem('bitchord-site-locale', locale)
    window.localStorage.setItem('bitchord_lang', locale)
  }, [content.docTitle, locale])

  useEffect(() => {
    const onScroll = () => {
      let current = content.sections[0].id
      for (const sec of content.sections) {
        const el = document.getElementById(sec.id)
        if (el && el.getBoundingClientRect().top <= 180) {
          current = sec.id
        }
      }
      setActiveSectionId(current)
    }
    onScroll()
    window.addEventListener('scroll', onScroll, { passive: true })
    return () => window.removeEventListener('scroll', onScroll)
  }, [content.sections])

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

      {/* Top Glass Header matching Homepage */}
      <header className="sticky top-0 z-40 px-[clamp(1rem,3.5vw,4.5rem)] pt-[clamp(0.85rem,1.6vh,1.5rem)] pointer-events-none">
        <nav
          aria-label="Primary"
          className="mx-auto flex max-w-[min(91vw,1440px)] items-center justify-between gap-2 sm:gap-4 rounded-full border border-white/12 bg-black/75 px-3.5 sm:px-5 py-2 sm:py-2.5 backdrop-blur-xl shadow-[0_14px_40px_rgba(0,0,0,0.68)] pointer-events-auto"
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
                {navCopy.home}
              </a>
            </li>
            <li>
              <a href="./releases.html" className="font-medium text-white/60 transition-colors hover:text-white">
                {navCopy.releases}
              </a>
            </li>
            <li>
              <a
                href="./privacy.html"
                aria-current={page === 'privacy' ? 'page' : undefined}
                className={`relative py-1 transition-colors ${
                  page === 'privacy' ? 'font-semibold text-[#f5f5f7]' : 'font-medium text-white/60 hover:text-white'
                }`}
              >
                {navCopy.privacy}
                {page === 'privacy' && (
                  <span aria-hidden="true" className="pointer-events-none absolute inset-x-0 -bottom-1 h-[2px] rounded-full bg-[#ff2d55]" />
                )}
              </a>
            </li>
            <li>
              <a
                href="./terms.html"
                aria-current={page === 'terms' ? 'page' : undefined}
                className={`relative py-1 transition-colors ${
                  page === 'terms' ? 'font-semibold text-[#f5f5f7]' : 'font-medium text-white/60 hover:text-white'
                }`}
              >
                {navCopy.terms}
                {page === 'terms' && (
                  <span aria-hidden="true" className="pointer-events-none absolute inset-x-0 -bottom-1 h-[2px] rounded-full bg-[#ff2d55]" />
                )}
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
                        layoutId="legal-locale-pill"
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
              {navCopy.download}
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
                  <a href="./index.html" className="block rounded-xl px-3.5 py-2 font-medium text-white/75 hover:bg-white/[0.06] hover:text-white">
                    {navCopy.home}
                  </a>
                </li>
                <li>
                  <a href="./releases.html" className="block rounded-xl px-3.5 py-2 font-medium text-white/75 hover:bg-white/[0.06] hover:text-white">
                    {navCopy.releases}
                  </a>
                </li>
                <li>
                  <a href="./index.html#download" className="block rounded-xl px-3.5 py-2 font-medium text-[#ff8aa2] hover:bg-white/[0.06]">
                    {navCopy.download}
                  </a>
                </li>
                <li>
                  <a
                    href="./privacy.html"
                    aria-current={page === 'privacy' ? 'page' : undefined}
                    className={`block rounded-xl px-3.5 py-2 ${
                      page === 'privacy' ? 'bg-white/[0.08] font-semibold text-white' : 'font-medium text-white/75 hover:bg-white/[0.06] hover:text-white'
                    }`}
                  >
                    {navCopy.privacy}
                  </a>
                </li>
                <li>
                  <a
                    href="./terms.html"
                    aria-current={page === 'terms' ? 'page' : undefined}
                    className={`block rounded-xl px-3.5 py-2 ${
                      page === 'terms' ? 'bg-white/[0.08] font-semibold text-white' : 'font-medium text-white/75 hover:bg-white/[0.06] hover:text-white'
                    }`}
                  >
                    {navCopy.terms}
                  </a>
                </li>
              </ul>
            </motion.div>
          )}
        </AnimatePresence>
      </header>

      {/* Main Content */}
      <main id="main-content" className="relative z-10 mx-auto max-w-[min(91vw,1440px)] px-[clamp(1.25rem,3.5vw,4.5rem)] pt-[clamp(3rem,6vh,5rem)] pb-[clamp(3.5rem,7vh,5.5rem)]">
        <div className="grid items-start gap-[clamp(2rem,4vw,4.5rem)] lg:grid-cols-[270px_1fr]">
          {/* Sticky Section Navigator */}
          <aside className="lg:sticky lg:top-28 flex flex-col gap-5">
            <a
              href="./index.html"
              className="inline-flex w-fit items-center gap-2 text-[0.875rem] font-medium text-white/60 transition-colors hover:text-white"
            >
              <ArrowLeft className="h-4 w-4" aria-hidden="true" />
              <span>{navCopy.backHome}</span>
            </a>

            <div className="hidden lg:flex flex-col gap-2 border-l border-white/10 pl-4">
              <h2 className="pb-1 text-[0.875rem] font-semibold text-white/65">
                {navCopy.onThisPage}
              </h2>
              {content.sections.map((sec) => {
                const isActive = activeSectionId === sec.id
                return (
                  <a
                    key={sec.id}
                    href={`#${sec.id}`}
                    className={`relative py-1 text-[0.875rem] leading-snug transition-colors ${
                      isActive ? 'font-semibold text-[#f5f5f7]' : 'text-white/55 hover:text-white'
                    }`}
                  >
                    {isActive && (
                      <motion.span
                        layoutId="legal-toc-active"
                        aria-hidden="true"
                        transition={{ type: 'spring', stiffness: 420, damping: 34 }}
                        className="absolute -left-[17px] top-1.5 bottom-1.5 w-[2px] rounded-full bg-[#ff2d55]"
                      />
                    )}
                    {sec.title}
                  </a>
                )
              })}
            </div>
          </aside>

          {/* Header & Clauses */}
          <div className="flex flex-col gap-6">
            <motion.header
              initial={reducedMotion ? false : { opacity: 0, y: 18 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.45, ease: EASE_OUT }}
              className="flex flex-col gap-2 pb-2"
            >
              <h1 className="legal-heading text-[clamp(2.1rem,1.25rem+2.5vw,3.5rem)] font-bold leading-[1.08] tracking-[-0.03em] text-[#f5f5f7]">
                {content.title}
              </h1>
              <p className="text-[0.95rem] text-white/50">{content.updated}</p>
            </motion.header>

            <div className="flex flex-col gap-5">
              {content.sections.map((sec, idx) => (
                <LegalArticleCard
                  key={sec.id}
                  section={sec}
                  index={idx}
                  reducedMotion={reducedMotion}
                  locale={locale}
                />
              ))}
            </div>
          </div>
        </div>

        {/* Footer */}
        <footer className="mt-[clamp(3.5rem,7vh,5.5rem)] flex flex-col items-start justify-between gap-4 border-t border-white/10 pt-8 text-[0.875rem] text-white/45 sm:flex-row sm:items-center">
          <p>{navCopy.footerCopy}</p>
          <div className="flex flex-wrap items-center gap-5 text-white/70">
            <a href="./index.html" className="transition-colors hover:text-white">
              {navCopy.home}
            </a>
            <a href="./releases.html" className="transition-colors hover:text-white">
              {navCopy.releases}
            </a>
            <a href="./privacy.html" className="transition-colors hover:text-white">
              {navCopy.privacy}
            </a>
            <a href="./terms.html" className="transition-colors hover:text-white">
              {navCopy.terms}
            </a>
            <a
              href={`https://github.com/${REPO_SLUG}`}
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              {navCopy.footerSource}
            </a>
            <a
              href={`https://github.com/${REPO_SLUG}/blob/main/DESKTOP.md`}
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              {navCopy.footerGuide}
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
