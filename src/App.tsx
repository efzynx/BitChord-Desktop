import { useCallback, useEffect, useState } from 'react'
import { MotionConfig } from 'motion/react'
import { CommunityDeck3D } from './components/CommunityDeck3D'
import { DownloadStage3D } from './components/DownloadStage3D'
import { Navbar } from './components/Navbar'
import { ShowcaseStage3D } from './components/ShowcaseStage3D'
import { StoryStage3D } from './components/StoryStage3D'
import { COPY, FALLBACK_VERSION, REPO_SLUG, type Locale } from './data/showcase'

export function App() {
  const [locale, setLocale] = useState<Locale>(() => {
    const saved = window.localStorage.getItem('bitchord-site-locale') || window.localStorage.getItem('bitchord_lang')
    if (saved === 'en' || saved === 'id') return saved
    return navigator.language.toLowerCase().startsWith('id') ? 'id' : 'en'
  })
  const [latestTag, setLatestTag] = useState(FALLBACK_VERSION)
  const [releaseUrl, setReleaseUrl] = useState(`https://github.com/${REPO_SLUG}/releases/tag/${FALLBACK_VERSION}`)
  const [activeNav, setActiveNav] = useState<'showcase' | 'download' | 'about' | 'support'>('showcase')
  const [hasScrolled, setHasScrolled] = useState(false)

  const handleReleaseResolved = useCallback((tag: string, url: string) => {
    setLatestTag(tag)
    setReleaseUrl(url)
  }, [])

  useEffect(() => {
    document.documentElement.lang = locale
    window.localStorage.setItem('bitchord-site-locale', locale)
    window.localStorage.setItem('bitchord_lang', locale)
  }, [locale])

  useEffect(() => {
    const updateScrollState = () => {
      const y = window.scrollY
      setHasScrolled(y > 60)

      const supportEl = document.getElementById('support')
      const aboutEl = document.getElementById('about')
      const downloadEl = document.getElementById('download')
      const vh = window.innerHeight

      if (supportEl && supportEl.getBoundingClientRect().top <= vh * 0.55) {
        setActiveNav('support')
      } else if (aboutEl && aboutEl.getBoundingClientRect().top <= vh * 0.55) {
        setActiveNav('about')
      } else if (downloadEl && downloadEl.getBoundingClientRect().top <= vh * 0.55) {
        setActiveNav('download')
      } else {
        setActiveNav('showcase')
      }
    }

    updateScrollState()
    window.addEventListener('scroll', updateScrollState, { passive: true })
    return () => window.removeEventListener('scroll', updateScrollState)
  }, [])

  const t = COPY[locale]

  return (
    <MotionConfig reducedMotion="user">
      <a href="#main-content" className="skip-link visually-hidden">
        {t.skipLink}
      </a>

      <Navbar
        locale={locale}
        onLocaleChange={setLocale}
        activeNav={activeNav}
        hasScrolled={hasScrolled}
        latestTag={latestTag}
      />

      <main id="main-content" tabIndex={-1}>
        <ShowcaseStage3D locale={locale} latestTag={latestTag} />
        <DownloadStage3D
          locale={locale}
          latestTag={latestTag}
          releaseUrl={releaseUrl}
          onReleaseResolved={handleReleaseResolved}
        />
        <StoryStage3D locale={locale} />
        <CommunityDeck3D locale={locale} />
      </main>
    </MotionConfig>
  )
}

export default App
