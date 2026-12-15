import { useCallback, useEffect, useRef, useState } from 'react'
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
  type MotionValue,
} from 'motion/react'
import { ArrowRight, AudioLines, ChevronLeft, ChevronRight, Layers, ShieldCheck } from 'lucide-react'
import {
  COPY,
  REPO_SLUG,
  STORY_BEATS,
  type Locale,
  type StoryBeat,
} from '../data/showcase'

interface StoryStage3DProps {
  locale: Locale
}

function BeatSurfaceContent({
  beat,
  locale,
}: {
  beat: StoryBeat
  locale: Locale
}) {
  const HeaderIcon = beat.id === 'runtime' ? Layers : beat.id === 'audio' ? AudioLines : ShieldCheck

  return (
    <div className="flex min-h-[320px] lg:min-h-0 lg:aspect-video w-full flex-col justify-between gap-4 bg-[linear-gradient(155deg,#0c0e17_0%,#06070c_100%)] p-[clamp(1.25rem,2vw,2.25rem)]">
      <div className="flex items-center justify-between border-b border-white/10 pb-3.5">
        <div className="flex items-center gap-2.5">
          <span className="grid h-9 w-9 place-items-center rounded-xl border border-[#ff2d55]/35 bg-[#ff2d55]/14 text-[#ff7a96]">
            <HeaderIcon className="h-4.5 w-4.5" aria-hidden="true" />
          </span>
          <div>
            <div className="text-[15px] font-bold text-[#f5f5f7]">{beat.navLabel[locale]}</div>
            <div className="text-[12px] text-white/50">{beat.metricSecondary[locale]}</div>
          </div>
        </div>
        <span className="tabular-nums rounded-full border border-white/12 bg-white/[0.05] px-3 py-1 text-[12px] font-semibold text-white/80">
          {beat.metricPrimary}
        </span>
      </div>

      <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
        {beat.specs.map((spec) => (
          <div
            key={spec.label.en}
            className="rounded-2xl border border-white/10 bg-white/[0.03] px-4 py-3"
          >
            <div className="text-[11.5px] font-medium text-white/48">{spec.label[locale]}</div>
            <div className="mt-1 text-[13.5px] font-semibold text-[#f5f5f7] leading-snug">{spec.value}</div>
          </div>
        ))}
      </div>

      <div className="flex items-center justify-between border-t border-white/10 pt-3 text-[12px] text-white/50">
        <span className="inline-flex items-center gap-1.5">
          <Layers className="h-3.5 w-3.5 text-[#ff7a96]" aria-hidden="true" />
          <span>efzynx/BitChord-Desktop</span>
        </span>
        {beat.id === 'origins' && (
          <a
            href={`https://github.com/${REPO_SLUG}/blob/main/LICENSE`}
            target="_blank"
            rel="noopener noreferrer"
            onPointerDown={(e) => e.stopPropagation()}
            className="font-medium text-[#ff7a96] hover:underline"
          >
            GPLv3 License &rarr;
          </a>
        )}
      </div>
    </div>
  )
}

function StoryCard3D({
  beat,
  index,
  activeIndex,
  smoothIndex,
  reducedMotion,
  isHeld,
  onHoldChange,
  onSelect,
  locale,
}: {
  beat: StoryBeat
  index: number
  activeIndex: number
  smoothIndex: MotionValue<number>
  reducedMotion: boolean
  isHeld: boolean
  onHoldChange: (held: boolean) => void
  onSelect: (idx: number) => void
  locale: Locale
}) {
  const isActive = index === activeIndex
  const isNextCorner = index === activeIndex + 1

  const d = useTransform(smoothIndex, (v) => v - index)
  const x = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], ['24vw', '20vw', '10vw', '0vw', '-9vw', '-16vw', '-20vw'])
  const y = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], ['22dvh', '18dvh', '7dvh', '0dvh', '-12dvh', '-22dvh', '-28dvh'])
  const scale = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], [0.22, 0.28, 0.72, 1, 0.66, 0.34, 0.24])
  const rotateY = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], [-10, -14, -56, 0, 44, 72, 82])
  const rotateZ = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], [-2, -3, -7, 0, -5, -12, -16])
  const opacity = useTransform(d, [-1.35, -1, -0.6, 0, 0.65, 1.02], [0, 0.84, 0.96, 1, 0.45, 0])
  const zIndex = useTransform(d, (val) => {
    const dist = Math.abs(val)
    if (dist < 0.38) return 30
    if (val > -1.2 && val < 0) return 20
    return 10
  })

  const rawTiltX = useMotionValue(0)
  const rawTiltY = useMotionValue(0)
  const rawShiftX = useMotionValue(0)
  const rawShiftY = useMotionValue(0)
  const rawHoldScale = useMotionValue(1)
  const rawGlowX = useMotionValue(50)
  const rawGlowY = useMotionValue(50)

  const springCfg = { stiffness: 250, damping: 18, mass: 0.85 }
  const tiltX = useSpring(rawTiltX, springCfg)
  const tiltY = useSpring(rawTiltY, springCfg)
  const shiftX = useSpring(rawShiftX, springCfg)
  const shiftY = useSpring(rawShiftY, springCfg)
  const holdScale = useSpring(rawHoldScale, { stiffness: 320, damping: 22 })
  const sheenBg = useMotionTemplate`radial-gradient(420px circle at ${rawGlowX}% ${rawGlowY}%, rgba(255,45,85,0.2), rgba(255,255,255,0.05) 38%, transparent 72%)`

  const heldRef = useRef(false)
  const dragStartRef = useRef<{ x: number; y: number } | null>(null)
  const frameRef = useRef<HTMLDivElement>(null)

  const resetPointer = useCallback(() => {
    heldRef.current = false
    dragStartRef.current = null
    onHoldChange(false)
    rawTiltX.set(0)
    rawTiltY.set(0)
    rawShiftX.set(0)
    rawShiftY.set(0)
    rawHoldScale.set(1)
    rawGlowX.set(50)
    rawGlowY.set(50)
  }, [onHoldChange, rawGlowX, rawGlowY, rawHoldScale, rawShiftX, rawShiftY, rawTiltX, rawTiltY])

  useEffect(() => {
    if (!isActive && heldRef.current) resetPointer()
  }, [isActive, resetPointer])

  const applyPointerTilt = (clientX: number, clientY: number, strong: boolean) => {
    if (reducedMotion || !frameRef.current) return
    const rect = frameRef.current.getBoundingClientRect()
    const nx = Math.max(-1, Math.min(1, ((clientX - rect.left) / rect.width) * 2 - 1))
    const ny = Math.max(-1, Math.min(1, ((clientY - rect.top) / rect.height) * 2 - 1))
    rawGlowX.set(((nx + 1) / 2) * 100)
    rawGlowY.set(((ny + 1) / 2) * 100)
    if (strong && dragStartRef.current) {
      const dx = (clientX - dragStartRef.current.x) * 0.72
      const dy = (clientY - dragStartRef.current.y) * 0.72
      rawShiftX.set(dx)
      rawShiftY.set(dy)
      rawTiltY.set(Math.max(-18, Math.min(18, dx * 0.08 + nx * 8)))
      rawTiltX.set(Math.max(-14, Math.min(14, -dy * 0.08 - ny * 6)))
    } else {
      rawTiltY.set(nx * 4.5)
      rawTiltX.set(-ny * 3.5)
      rawShiftX.set(0)
      rawShiftY.set(0)
    }
  }

  if (reducedMotion) {
    if (!isActive) return null
    return (
      <motion.div
        key={beat.id}
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        exit={{ opacity: 0 }}
        transition={{ duration: 0.25 }}
        className="w-full max-w-[820px] mx-auto overflow-hidden rounded-[20px] border border-white/15 bg-[#090a0f] shadow-[0_32px_72px_rgba(0,0,0,0.85)]"
      >
        <BeatSurfaceContent beat={beat} locale={locale} />
      </motion.div>
    )
  }

  return (
    <motion.div
      style={{ x, y, scale, rotateY, rotateZ, opacity, zIndex, transformPerspective: 1400 }}
      className={`absolute inset-0 flex items-center justify-center preserve-3d backface-hidden ${
        isActive || isNextCorner ? 'pointer-events-auto' : 'pointer-events-none'
      }`}
      aria-hidden={!isActive && !isNextCorner}
    >
      <motion.div
        ref={frameRef}
        style={
          isActive
            ? {
                x: shiftX,
                y: shiftY,
                rotateX: tiltX,
                rotateY: tiltY,
                scale: holdScale,
                transformPerspective: 1400,
              }
            : undefined
        }
        onClick={isNextCorner ? () => onSelect(index) : undefined}
        onPointerDown={(e) => {
          if (!isActive || e.button !== 0) return
          e.currentTarget.setPointerCapture(e.pointerId)
          heldRef.current = true
          dragStartRef.current = { x: e.clientX, y: e.clientY }
          onHoldChange(true)
          rawHoldScale.set(1.03)
          applyPointerTilt(e.clientX, e.clientY, true)
        }}
        onPointerMove={(e) => {
          if (!isActive) return
          if (heldRef.current) applyPointerTilt(e.clientX, e.clientY, true)
        }}
        onPointerUp={() => {
          if (isActive) resetPointer()
        }}
        onPointerCancel={() => {
          if (isActive) resetPointer()
        }}
        onPointerLeave={() => {
          if (isActive && !heldRef.current) resetPointer()
        }}
        className={`relative w-[min(44vw,calc(55dvh*16/9),960px)] touch-pan-y select-none preserve-3d ${
          isActive ? (isHeld ? 'cursor-grabbing' : 'cursor-grab') : 'cursor-pointer'
        }`}
      >
        <div
          className={`relative overflow-hidden rounded-[20px] transition-colors duration-200 shadow-[0_36px_80px_rgba(0,0,0,0.88)] ${
            isHeld ? 'border-2 border-[#ff2d55]/65' : 'border border-white/15 hover:border-white/25'
          }`}
        >
          <BeatSurfaceContent beat={beat} locale={locale} />
          {isActive && (
            <motion.div
              aria-hidden="true"
              style={{ background: sheenBg }}
              className={`pointer-events-none absolute inset-0 transition-opacity duration-200 ${
                isHeld ? 'opacity-100' : 'opacity-0'
              }`}
            />
          )}
        </div>
      </motion.div>
    </motion.div>
  )
}

export function StoryStage3D({ locale }: StoryStage3DProps) {
  const trackRef = useRef<HTMLElement>(null)
  const mobileCardRefs = useRef<Array<HTMLDivElement | null>>([])
  const reducedMotion = !!useReducedMotion()
  const t = COPY[locale]

  const [activeIndex, setActiveIndex] = useState(0)
  const [isHeld, setIsHeld] = useState(false)

  const { scrollYProgress } = useScroll({
    target: trackRef,
    offset: ['start start', 'end end'],
  })

  const rawIndex = useTransform(scrollYProgress, [0, 1], [0, STORY_BEATS.length - 1])
  const smoothIndex = useSpring(rawIndex, {
    stiffness: 250,
    damping: 30,
    mass: 0.45,
  })

  useMotionValueEvent(rawIndex, 'change', (latest) => {
    const snapped = Math.max(0, Math.min(STORY_BEATS.length - 1, Math.round(latest)))
    if (snapped !== activeIndex) {
      setActiveIndex(snapped)
    }
  })

  const jumpToBeat = useCallback(
    (targetIdx: number) => {
      const clamped = Math.max(0, Math.min(STORY_BEATS.length - 1, targetIdx))
      if (!trackRef.current) {
        setActiveIndex(clamped)
        return
      }
      const rect = trackRef.current.getBoundingClientRect()
      const trackTop = window.scrollY + rect.top
      const span = Math.max(1, trackRef.current.offsetHeight - window.innerHeight)
      const targetY = trackTop + (clamped / (STORY_BEATS.length - 1)) * span
      window.scrollTo({
        top: targetY,
        behavior: reducedMotion ? 'auto' : 'smooth',
      })
      setActiveIndex(clamped)
    },
    [reducedMotion]
  )

  const beat = STORY_BEATS[activeIndex]
  const nextBeat = activeIndex < STORY_BEATS.length - 1 ? STORY_BEATS[activeIndex + 1] : null

  return (
    <section
      id="about"
      ref={trackRef}
      aria-label={t.navAbout}
      onKeyDown={(e) => {
        if (e.key === 'ArrowRight') {
          e.preventDefault()
          jumpToBeat(activeIndex + 1)
        } else if (e.key === 'ArrowLeft') {
          e.preventDefault()
          jumpToBeat(activeIndex - 1)
        }
      }}
      className="relative scroll-mt-[clamp(4.5rem,9vh,6.5rem)] border-t border-white/10 bg-[#020306] lg:h-[260vh]"
    >
      {/* Desktop Sticky 3D Story Stage */}
      <div className="hidden lg:flex sticky top-0 min-h-dvh w-full flex-col justify-between overflow-hidden px-[clamp(1.25rem,3.5vw,4.5rem)] pt-[clamp(4.75rem,9vh,7rem)] pb-[clamp(1.5rem,3vh,2.75rem)]">
        <motion.div
          aria-hidden="true"
          animate={{ background: `radial-gradient(56% 58% at 54% 48%, ${beat.glowColor}, transparent 68%)` }}
          transition={{ duration: reducedMotion ? 0 : 0.7 }}
          className="pointer-events-none absolute inset-0"
        />

        <div className="relative z-10 mx-auto grid w-full max-w-[min(91vw,1920px)] flex-1 grid-cols-[clamp(250px,24vw,460px)_1fr_clamp(170px,14vw,260px)] items-center gap-[clamp(1.25rem,2.2vw,3rem)]">
          {/* Left Beat Explanation */}
          <div className="flex flex-col items-start gap-[clamp(1rem,1.4vw,1.75rem)]">
            <div className="flex items-center gap-3">
              <motion.button
                type="button"
                whileHover={activeIndex > 0 ? { scale: 1.07 } : undefined}
                whileTap={activeIndex > 0 ? { scale: 0.94 } : undefined}
                onClick={() => jumpToBeat(activeIndex - 1)}
                disabled={activeIndex === 0}
                aria-label="Previous story beat"
                className="grid h-[clamp(36px,2.5vw,46px)] w-[clamp(36px,2.5vw,46px)] place-items-center rounded-full border border-white/12 bg-white/[0.06] text-white/80 transition-colors hover:bg-white/12 hover:text-white disabled:opacity-30 disabled:pointer-events-none"
              >
                <ChevronLeft className="h-4 w-4" aria-hidden="true" />
              </motion.button>
              <motion.button
                type="button"
                whileHover={activeIndex < STORY_BEATS.length - 1 ? { scale: 1.07 } : undefined}
                whileTap={activeIndex < STORY_BEATS.length - 1 ? { scale: 0.94 } : undefined}
                onClick={() => jumpToBeat(activeIndex + 1)}
                disabled={activeIndex === STORY_BEATS.length - 1}
                aria-label="Next story beat"
                className="grid h-[clamp(36px,2.5vw,46px)] w-[clamp(36px,2.5vw,46px)] place-items-center rounded-full border border-white/12 bg-white/[0.06] text-white/80 transition-colors hover:bg-white/12 hover:text-white disabled:opacity-30 disabled:pointer-events-none"
              >
                <ChevronRight className="h-4 w-4" aria-hidden="true" />
              </motion.button>
            </div>

            <AnimatePresence mode="wait">
              <motion.div
                key={beat.id}
                initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 14 }}
                animate={{ opacity: 1, y: 0 }}
                exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -10 }}
                transition={{ duration: reducedMotion ? 0.15 : 0.28, ease: [0.16, 1, 0.3, 1] }}
                className="flex flex-col gap-[clamp(0.75rem,1.2vw,1.35rem)]"
              >
                <h2 className="whitespace-pre-line text-[clamp(2.1rem,3.3vw,4.1rem)] font-bold leading-[1.06] tracking-[-0.03em] text-[#f5f5f7]">
                  {beat.title[locale]}
                </h2>
                <p className="max-w-[clamp(280px,24vw,460px)] text-[clamp(14px,1.02vw,18.5px)] leading-[1.6] text-white/74">
                  {beat.description[locale]}
                </p>
              </motion.div>
            </AnimatePresence>

            <motion.a
              href="./releases.html"
              whileHover={{ y: -2 }}
              whileTap={{ scale: 0.97 }}
              transition={{ type: 'spring', stiffness: 450, damping: 28 }}
              className="mt-1 inline-flex min-h-[clamp(40px,2.8vw,48px)] items-center gap-2 rounded-full border border-white/16 bg-white/[0.07] px-5 py-2.5 text-[clamp(13.5px,0.95vw,16px)] font-semibold text-white transition-colors hover:border-[#ff2d55]/50 hover:bg-white/[0.12]"
            >
              <span>{t.allReleases}</span>
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </motion.a>
          </div>

          {/* Center 3D Orbital Flip Plates */}
          <div className="relative h-[clamp(360px,56dvh,640px)] w-full">
            {STORY_BEATS.map((item, idx) => (
              <StoryCard3D
                key={item.id}
                beat={item}
                index={idx}
                activeIndex={activeIndex}
                smoothIndex={smoothIndex}
                reducedMotion={reducedMotion}
                isHeld={isHeld}
                onHoldChange={setIsHeld}
                onSelect={jumpToBeat}
                locale={locale}
              />
            ))}
          </div>

          {/* Right Chapter Dots */}
          <div className="flex flex-col items-start gap-3 justify-self-end">
            <AnimatePresence mode="wait">
              <motion.div
                key={beat.id}
                initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0 }}
                transition={{ duration: 0.22 }}
                className="flex flex-col gap-1.5"
              >
                <div className="tabular-nums text-[clamp(30px,2.4vw,46px)] font-bold leading-none tracking-tight text-[#f5f5f7]">
                  {beat.metricPrimary}
                </div>
                <div className="text-[clamp(13px,0.95vw,17px)] text-white/50">{beat.metricSecondary[locale]}</div>
              </motion.div>
            </AnimatePresence>

            <div className="mt-3 flex flex-wrap gap-2.5">
              {STORY_BEATS.map((item, idx) => {
                const selected = idx === activeIndex
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => jumpToBeat(idx)}
                    aria-label={item.navLabel[locale]}
                    aria-current={selected ? 'step' : undefined}
                    className={`tabular-nums relative grid h-[clamp(36px,2.5vw,46px)] w-[clamp(36px,2.5vw,46px)] place-items-center rounded-full text-[clamp(13px,0.9vw,15px)] font-medium transition-colors active:scale-95 ${
                      selected
                        ? 'text-black font-semibold'
                        : 'border border-white/10 bg-white/[0.06] text-white/65 hover:border-white/25 hover:text-white'
                    }`}
                  >
                    {selected && (
                      <motion.span
                        layoutId="story-dot-active"
                        aria-hidden="true"
                        transition={{ type: 'spring', stiffness: 440, damping: 32 }}
                        className="absolute inset-0 rounded-full bg-[#f5f5f7] shadow-[0_4px_18px_rgba(255,255,255,0.24)]"
                      />
                    )}
                    <span className="relative z-10">{item.indexLabel}</span>
                  </button>
                )
              })}
            </div>
          </div>
        </div>

        {/* Bottom Anchor Strip */}
        <div className="relative z-10 mx-auto flex w-full max-w-[min(91vw,1920px)] items-center justify-between text-[clamp(12px,0.88vw,15px)] text-white/45">
          <span>{isHeld ? t.heldHintActive : t.holdHint}</span>
          {nextBeat ? (
            <button
              type="button"
              onClick={() => jumpToBeat(activeIndex + 1)}
              className="font-medium text-white/60 transition-colors hover:text-white"
            >
              {t.nextPrefix} {nextBeat.navLabel[locale]}
            </button>
          ) : (
            <a href="#support" className="font-medium text-[#ff7a96] transition-colors hover:text-[#ff2d55]">
              {t.storyNextChapter} &darr;
            </a>
          )}
        </div>
      </div>

      {/* Mobile & Tablet Carousel (< 1024px) */}
      <div className="relative flex flex-col gap-6 px-[clamp(1.25rem,4vw,2.5rem)] py-14 lg:hidden">
        <div className="flex flex-col gap-3">
          <h2 className="whitespace-pre-line text-[clamp(1.85rem,4.5vw,2.75rem)] font-bold leading-[1.1] tracking-[-0.03em] text-[#f5f5f7]">
            {beat.title[locale]}
          </h2>
          <p className="max-w-[60ch] text-[14.5px] leading-[1.55] text-white/72">{beat.description[locale]}</p>
        </div>

        <div
          role="region"
          aria-label={t.navAbout}
          tabIndex={0}
          className="-mx-[clamp(1.25rem,4vw,2.5rem)] flex snap-x snap-mandatory gap-4 overflow-x-auto px-[clamp(1.25rem,4vw,2.5rem)] pb-2"
          onScroll={(e) => {
            const el = e.currentTarget
            const idx = Math.round(el.scrollLeft / Math.max(1, el.clientWidth * 0.78))
            if (idx >= 0 && idx < STORY_BEATS.length && idx !== activeIndex) {
              setActiveIndex(idx)
            }
          }}
        >
          {STORY_BEATS.map((item, idx) => (
            <div
              key={item.id}
              ref={(el) => {
                mobileCardRefs.current[idx] = el
              }}
              className="w-[88vw] sm:w-[74vw] max-w-[680px] shrink-0 snap-center"
            >
              <div
                onClick={() => setActiveIndex(idx)}
                className={`overflow-hidden rounded-[18px] border transition-colors ${
                  idx === activeIndex ? 'border-[#ff2d55]/55' : 'border-white/12'
                }`}
              >
                <BeatSurfaceContent beat={item} locale={locale} />
              </div>
              <div className="mt-2.5 flex items-baseline justify-between text-[13px]">
                <span className="font-semibold text-white">{item.navLabel[locale]}</span>
                <span className="tabular-nums text-white/45">{item.metricPrimary}</span>
              </div>
            </div>
          ))}
        </div>

        <div className="flex items-center justify-center gap-2.5">
          {STORY_BEATS.map((item, idx) => {
            const selected = idx === activeIndex
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => {
                  setActiveIndex(idx)
                  mobileCardRefs.current[idx]?.scrollIntoView({
                    behavior: reducedMotion ? 'auto' : 'smooth',
                    inline: 'center',
                    block: 'nearest',
                  })
                }}
                aria-label={item.navLabel[locale]}
                aria-current={selected ? 'step' : undefined}
                className={`tabular-nums relative grid h-8 w-8 place-items-center rounded-full text-[12px] font-medium ${
                  selected ? 'bg-[#f5f5f7] text-black font-semibold' : 'border border-white/12 bg-white/5 text-white/65'
                }`}
              >
                {item.indexLabel}
              </button>
            )
          })}
        </div>
      </div>
    </section>
  )
}
