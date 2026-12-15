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
import { ArrowRight, ChevronLeft, ChevronRight } from 'lucide-react'
import { COPY, SHOWCASE_STAGES, type Locale, type StageScreen } from '../data/showcase'

interface ShowcaseStage3DProps {
  locale: Locale
  latestTag: string
}

interface StageCard3DProps {
  stage: StageScreen
  index: number
  activeIndex: number
  smoothIndex: MotionValue<number>
  reducedMotion: boolean
  isHeld: boolean
  onHoldChange: (held: boolean) => void
  onSelect: (index: number) => void
  locale: Locale
}

function StageCard3D({
  stage,
  index,
  activeIndex,
  smoothIndex,
  reducedMotion,
  isHeld,
  onHoldChange,
  onSelect,
  locale,
}: StageCard3DProps) {
  const isActive = index === activeIndex
  const isNextCorner = index === activeIndex + 1

  // Continuous relative scroll progress for orbital 3D flip choreography
  const d = useTransform(smoothIndex, (v) => v - index)

  const x = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], ['26vw', '22.5vw', '11vw', '0vw', '-10vw', '-17vw', '-21vw'])
  const y = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], ['24dvh', '20dvh', '8dvh', '0dvh', '-13dvh', '-24dvh', '-30dvh'])
  const scale = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], [0.22, 0.28, 0.72, 1, 0.66, 0.34, 0.24])
  const rotateY = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], [-10, -14, -58, 0, 46, 74, 82])
  const rotateZ = useTransform(d, [-1.45, -1, -0.5, 0, 0.5, 1, 1.35], [-2, -3, -7, 0, -6, -13, -16])
  const opacity = useTransform(d, [-1.35, -1, -0.6, 0, 0.65, 1.02], [0, 0.86, 0.96, 1, 0.45, 0])
  const zIndex = useTransform(d, (val) => {
    const dist = Math.abs(val)
    if (dist < 0.38) return 30
    if (val > -1.2 && val < 0) return 20
    return 10
  })

  // Interactive pointer hold / drag 3D wobble physics (for active stage)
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
  const sheenBg = useMotionTemplate`radial-gradient(420px circle at ${rawGlowX}% ${rawGlowY}%, rgba(255,45,85,0.22), rgba(255,255,255,0.06) 38%, transparent 72%)`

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
    if (!isActive && heldRef.current) {
      resetPointer()
    }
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

  const isVisible = Math.abs(index - activeIndex) <= 1 || isNextCorner

  if (reducedMotion) {
    if (!isActive) return null
    return (
      <motion.div
        key={stage.id}
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        exit={{ opacity: 0 }}
        transition={{ duration: 0.25 }}
        className="w-full max-w-[820px] mx-auto"
      >
        <div className="overflow-hidden rounded-[18px] border border-white/15 bg-[#090a0f] shadow-[0_32px_72px_rgba(0,0,0,0.85)]">
          <img
            src={stage.image}
            alt={stage.imageAlt[locale]}
            width={1920}
            height={1080}
            className="block w-full aspect-video object-cover select-none"
            draggable={false}
          />
        </div>
      </motion.div>
    )
  }

  return (
    <motion.div
      style={{
        x,
        y,
        scale,
        rotateY,
        rotateZ,
        opacity,
        zIndex,
        transformPerspective: 1400,
      }}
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
        onClick={
          isNextCorner
            ? () => onSelect(index)
            : undefined
        }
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
          if (heldRef.current) {
            applyPointerTilt(e.clientX, e.clientY, true)
          } else if (e.pointerType === 'mouse') {
            applyPointerTilt(e.clientX, e.clientY, false)
          }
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
        className={`relative w-[min(44vw,calc(55dvh*16/9),1040px)] touch-pan-y select-none preserve-3d ${
          isActive ? (isHeld ? 'cursor-grabbing' : 'cursor-grab') : 'cursor-pointer'
        }`}
      >
        <div
          className={`relative overflow-hidden rounded-[18px] transition-colors duration-200 shadow-[0_36px_80px_rgba(0,0,0,0.88)] ${
            isHeld
              ? 'border-2 border-[#ff2d55]/65'
              : 'border border-white/15 hover:border-white/25'
          }`}
        >
          {isVisible && (
            <img
              src={stage.image}
              alt={stage.imageAlt[locale]}
              width={1920}
              height={1080}
              className="block w-full aspect-video object-cover select-none"
              draggable={false}
            />
          )}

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

export function ShowcaseStage3D({ locale, latestTag }: ShowcaseStage3DProps) {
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

  const rawIndex = useTransform(scrollYProgress, [0, 1], [0, SHOWCASE_STAGES.length - 1])
  const smoothIndex = useSpring(rawIndex, {
    stiffness: 260,
    damping: 32,
    mass: 0.45,
  })

  useMotionValueEvent(rawIndex, 'change', (latest) => {
    const snapped = Math.max(0, Math.min(SHOWCASE_STAGES.length - 1, Math.round(latest)))
    if (snapped !== activeIndex) {
      setActiveIndex(snapped)
    }
  })

  const jumpToStage = useCallback(
    (targetIdx: number) => {
      const clamped = Math.max(0, Math.min(SHOWCASE_STAGES.length - 1, targetIdx))
      if (!trackRef.current) {
        setActiveIndex(clamped)
        return
      }
      const rect = trackRef.current.getBoundingClientRect()
      const trackTop = window.scrollY + rect.top
      const scrollableSpan = Math.max(1, trackRef.current.offsetHeight - window.innerHeight)
      const targetY = trackTop + (clamped / (SHOWCASE_STAGES.length - 1)) * scrollableSpan
      window.scrollTo({
        top: targetY,
        behavior: reducedMotion ? 'auto' : 'smooth',
      })
      setActiveIndex(clamped)
    },
    [reducedMotion]
  )

  const stage = SHOWCASE_STAGES[activeIndex]
  const nextStage = activeIndex < SHOWCASE_STAGES.length - 1 ? SHOWCASE_STAGES[activeIndex + 1] : null

  return (
    <section
      id="top"
      ref={trackRef}
      aria-label={t.navShowcase}
      onKeyDown={(e) => {
        if (e.key === 'ArrowRight') {
          e.preventDefault()
          jumpToStage(activeIndex + 1)
        } else if (e.key === 'ArrowLeft') {
          e.preventDefault()
          jumpToStage(activeIndex - 1)
        }
      }}
      className="relative lg:h-[520vh]"
    >
      {/* Desktop Sticky Scrollytelling 3D Stage */}
      <div className="hidden lg:flex sticky top-0 min-h-dvh w-full flex-col justify-between overflow-hidden px-[clamp(1.25rem,3.5vw,4.5rem)] pt-[clamp(4.75rem,9vh,7rem)] pb-[clamp(1.5rem,3vh,2.75rem)]">
        {/* Adaptive atmospheric ambient glow per active screen */}
        <motion.div
          aria-hidden="true"
          animate={{ background: `radial-gradient(56% 58% at 54% 48%, ${stage.glowColor}, transparent 68%)` }}
          transition={{ duration: reducedMotion ? 0 : 0.7 }}
          className="pointer-events-none absolute inset-0"
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 bg-[radial-gradient(46%_50%_at_50%_46%,rgba(245,245,247,0.055),transparent_70%)]"
        />

        {/* Top hairline progress */}
        <div aria-hidden="true" className="fixed inset-x-0 top-0 z-50 h-[2px] bg-transparent">
          <motion.div
            style={{ scaleX: scrollYProgress, transformOrigin: '0% 50%' }}
            className="h-full bg-[#ff2d55]"
          />
        </div>

        {/* Main 3-Column Floating Stage */}
        <div className="relative z-10 mx-auto grid w-full max-w-[min(91vw,1920px)] flex-1 grid-cols-[clamp(250px,24vw,460px)_1fr_clamp(170px,14vw,260px)] items-center gap-[clamp(1.25rem,2.2vw,3rem)]">
          {/* Left Floating Editorial Explanation */}
          <div className="flex flex-col items-start gap-[clamp(1rem,1.4vw,1.75rem)]">
            <div className="flex items-center gap-3">
              <motion.button
                type="button"
                whileHover={activeIndex > 0 ? { scale: 1.07 } : undefined}
                whileTap={activeIndex > 0 ? { scale: 0.94 } : undefined}
                onClick={() => jumpToStage(activeIndex - 1)}
                disabled={activeIndex === 0}
                aria-label={t.prevScreen}
                className="grid h-[clamp(36px,2.5vw,46px)] w-[clamp(36px,2.5vw,46px)] place-items-center rounded-full border border-white/12 bg-white/[0.06] text-white/80 transition-colors hover:bg-white/12 hover:text-white disabled:opacity-30 disabled:pointer-events-none"
              >
                <ChevronLeft className="h-[clamp(16px,1.1vw,20px)] w-[clamp(16px,1.1vw,20px)]" aria-hidden="true" />
              </motion.button>
              <motion.button
                type="button"
                whileHover={activeIndex < SHOWCASE_STAGES.length - 1 ? { scale: 1.07 } : undefined}
                whileTap={activeIndex < SHOWCASE_STAGES.length - 1 ? { scale: 0.94 } : undefined}
                onClick={() => jumpToStage(activeIndex + 1)}
                disabled={activeIndex === SHOWCASE_STAGES.length - 1}
                aria-label={t.nextScreen}
                className="grid h-[clamp(36px,2.5vw,46px)] w-[clamp(36px,2.5vw,46px)] place-items-center rounded-full border border-white/12 bg-white/[0.06] text-white/80 transition-colors hover:bg-white/12 hover:text-white disabled:opacity-30 disabled:pointer-events-none"
              >
                <ChevronRight className="h-[clamp(16px,1.1vw,20px)] w-[clamp(16px,1.1vw,20px)]" aria-hidden="true" />
              </motion.button>
            </div>

            <AnimatePresence mode="wait">
              <motion.div
                key={stage.id}
                initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 14 }}
                animate={{ opacity: 1, y: 0 }}
                exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -10 }}
                transition={{ duration: reducedMotion ? 0.15 : 0.28, ease: [0.16, 1, 0.3, 1] }}
                className="flex flex-col gap-[clamp(0.75rem,1.2vw,1.35rem)]"
              >
                {activeIndex === 0 ? (
                  <h1 className="whitespace-pre-line text-[clamp(2.1rem,3.3vw,4.35rem)] font-bold leading-[1.06] tracking-[-0.03em] text-[#f5f5f7]">
                    {stage.title[locale]}
                  </h1>
                ) : (
                  <h2 className="whitespace-pre-line text-[clamp(2.1rem,3.3vw,4.35rem)] font-bold leading-[1.06] tracking-[-0.03em] text-[#f5f5f7]">
                    {stage.title[locale]}
                  </h2>
                )}
                <p className="max-w-[clamp(280px,24vw,460px)] text-[clamp(14px,1.02vw,19px)] leading-[1.6] text-white/74">
                  {stage.description[locale]}
                </p>
              </motion.div>
            </AnimatePresence>

            <div className="mt-1 flex flex-wrap items-center gap-3">
              <motion.a
                href="#download"
                whileHover={{ y: -2 }}
                whileTap={{ scale: 0.97 }}
                transition={{ type: 'spring', stiffness: 450, damping: 28 }}
                className="inline-flex min-h-[clamp(42px,3vw,52px)] items-center gap-2 rounded-full bg-[#f5f5f7] px-[clamp(1.15rem,1.4vw,1.75rem)] py-[clamp(0.6rem,0.72vw,0.85rem)] text-[clamp(13.5px,0.95vw,17px)] font-semibold text-black transition-colors hover:bg-white"
              >
                <span>{t.ctaDownloadLatest.replace('{ver}', latestTag)}</span>
                <ArrowRight className="h-[clamp(15px,1vw,19px)] w-[clamp(15px,1vw,19px)]" aria-hidden="true" />
              </motion.a>
              <a
                href="./releases.html"
                className="inline-flex min-h-[clamp(42px,3vw,52px)] items-center gap-1.5 rounded-full border border-white/15 bg-white/[0.06] px-[clamp(1rem,1.2vw,1.4rem)] py-[clamp(0.6rem,0.72vw,0.85rem)] text-[clamp(13px,0.9vw,16px)] font-medium text-white/85 transition-colors hover:border-white/30 hover:text-white"
              >
                <span>{t.viewReleaseNotes}</span>
              </a>
            </div>
          </div>

          {/* Center 3D Orbital Flip Showcase Stage */}
          <div className="relative h-[clamp(360px,56dvh,680px)] w-full">
            {SHOWCASE_STAGES.map((item, idx) => (
              <StageCard3D
                key={item.id}
                stage={item}
                index={idx}
                activeIndex={activeIndex}
                smoothIndex={smoothIndex}
                reducedMotion={reducedMotion}
                isHeld={isHeld}
                onHoldChange={setIsHeld}
                onSelect={jumpToStage}
                locale={locale}
              />
            ))}
          </div>

          {/* Right Open Metadata + Circular Stage Switcher */}
          <div className="flex flex-col items-start gap-3 justify-self-end">
            <AnimatePresence mode="wait">
              <motion.div
                key={stage.id}
                initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0 }}
                transition={{ duration: 0.22 }}
                className="flex flex-col gap-1.5"
              >
                <div className="tabular-nums text-[clamp(30px,2.5vw,50px)] font-bold leading-none tracking-tight text-[#f5f5f7]">
                  {stage.metricPrimary}
                </div>
                <div className="text-[clamp(13px,0.95vw,17px)] text-white/50">{stage.metricSecondary[locale]}</div>
              </motion.div>
            </AnimatePresence>

            <div className="mt-[clamp(0.75rem,1.2vw,1.25rem)] flex flex-col gap-3">
              <span className="text-[clamp(12.5px,0.88vw,15px)] font-medium text-white/65">{t.chooseView}</span>
              <div className="grid grid-cols-3 gap-[clamp(0.5rem,0.65vw,0.8rem)]">
                {SHOWCASE_STAGES.map((item, idx) => {
                  const selected = idx === activeIndex
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => jumpToStage(idx)}
                      aria-label={item.navLabel[locale]}
                      aria-current={selected ? 'step' : undefined}
                      className={`tabular-nums relative grid h-[clamp(36px,2.6vw,48px)] w-[clamp(36px,2.6vw,48px)] place-items-center rounded-full text-[clamp(13px,0.92vw,16px)] font-medium transition-colors active:scale-95 ${
                        selected
                          ? 'text-black font-semibold'
                          : 'border border-white/10 bg-white/[0.06] text-white/65 hover:border-white/25 hover:text-white'
                      }`}
                    >
                      {selected && (
                        <motion.span
                          layoutId="stage-dot-active"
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
        </div>

        {/* Bottom Whisper Anchors + Next Preview Label */}
        <div className="relative z-10 mx-auto grid w-full max-w-[min(91vw,1920px)] grid-cols-[1fr_auto_1fr] items-end gap-4">
          <div className="flex items-center gap-[clamp(1rem,1.4vw,1.75rem)] text-[clamp(12.5px,0.9vw,15.5px)] font-medium text-white/48">
            <a
              href="https://github.com/efzynx/BitChord-Desktop"
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              GitHub
            </a>
            <a
              href="https://github.com/efzynx/BitChord-Desktop/blob/main/DESKTOP.md"
              target="_blank"
              rel="noopener noreferrer"
              className="transition-colors hover:text-white"
            >
              Docs
            </a>
            <a
              href="https://ko-fi.com/efzynx"
              target="_blank"
              rel="noopener noreferrer"
              className="text-[#ff7a96] transition-colors hover:text-[#ff2d55]"
            >
              Ko-fi
            </a>
          </div>

          <div className="flex flex-col items-center gap-1.5 text-center">
            <AnimatePresence mode="wait">
              <motion.p
                key={stage.id}
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.24 }}
                className="whitespace-pre-line text-[clamp(16px,1.25vw,25px)] font-medium leading-[1.35] text-white/78"
              >
                {stage.anchorTagline[locale]}
              </motion.p>
            </AnimatePresence>
            <p className="text-[clamp(11.5px,0.8vw,14px)] text-white/42">{isHeld ? t.heldHintActive : t.holdHint}</p>
          </div>

          <div className="justify-self-end text-right">
            {nextStage ? (
              <button
                type="button"
                onClick={() => jumpToStage(activeIndex + 1)}
                className="text-[clamp(12px,0.88vw,15px)] font-medium text-white/55 transition-colors hover:text-white"
              >
                {t.nextPrefix} {nextStage.navLabel[locale]}
              </button>
            ) : (
              <a
                href="#download"
                className="text-[clamp(12px,0.88vw,15px)] font-medium text-[#ff7a96] transition-colors hover:text-[#ff2d55]"
              >
                {t.ctaDownload} &darr;
              </a>
            )}
          </div>
        </div>
      </div>

      {/* Mobile & Tablet Swipeable Showcase Stage (< 1024px) */}
      <div className="relative flex flex-col gap-6 px-[clamp(1.25rem,4vw,2.5rem)] pt-24 pb-12 lg:hidden">
        <motion.div
          aria-hidden="true"
          animate={{ background: `radial-gradient(65% 45% at 50% 24%, ${stage.glowColor}, transparent 72%)` }}
          transition={{ duration: reducedMotion ? 0 : 0.6 }}
          className="pointer-events-none absolute inset-0"
        />

        <div className="relative z-10 flex flex-col gap-3">
          <AnimatePresence mode="wait">
            <motion.div
              key={stage.id}
              initial={reducedMotion ? { opacity: 1 } : { opacity: 0, y: 10 }}
              animate={{ opacity: 1, y: 0 }}
              exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: -6 }}
              transition={{ duration: reducedMotion ? 0.12 : 0.24, ease: [0.16, 1, 0.3, 1] }}
              className="flex flex-col gap-3"
            >
              <h1 className="whitespace-pre-line text-[clamp(2rem,5vw,3rem)] font-bold leading-[1.1] tracking-[-0.03em] text-[#f5f5f7]">
                {stage.title[locale]}
              </h1>
              <p className="max-w-[60ch] text-[clamp(14.5px,2.2vw,17px)] leading-[1.55] text-white/74">
                {stage.description[locale]}
              </p>
            </motion.div>
          </AnimatePresence>
          <div className="flex flex-wrap items-center gap-2.5 pt-1">
            <motion.a
              href="#download"
              whileTap={{ scale: 0.96 }}
              className="inline-flex min-h-10 items-center gap-2 rounded-full bg-[#f5f5f7] px-5 py-2 text-[14px] font-semibold text-black"
            >
              <span>{t.ctaDownloadLatest.replace('{ver}', latestTag)}</span>
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </motion.a>
            <a
              href="./releases.html"
              className="inline-flex min-h-10 items-center rounded-full border border-white/15 bg-white/[0.06] px-4 py-2 text-[13.5px] font-medium text-white/85"
            >
              {t.viewReleaseNotes}
            </a>
          </div>
        </div>

        <div
          role="region"
          aria-label={t.navShowcase}
          tabIndex={0}
          className="relative z-10 -mx-[clamp(1.25rem,4vw,2.5rem)] flex snap-x snap-mandatory gap-4 overflow-x-auto px-[clamp(1.25rem,4vw,2.5rem)] pb-2"
          onScroll={(e) => {
            const el = e.currentTarget
            const idx = Math.round(el.scrollLeft / Math.max(1, el.clientWidth * 0.78))
            if (idx >= 0 && idx < SHOWCASE_STAGES.length && idx !== activeIndex) {
              setActiveIndex(idx)
            }
          }}
        >
          {SHOWCASE_STAGES.map((item, idx) => (
            <motion.div
              key={item.id}
              ref={(el) => {
                mobileCardRefs.current[idx] = el
              }}
              animate={{
                scale: idx === activeIndex ? 1 : 0.96,
                opacity: idx === activeIndex ? 1 : 0.72,
              }}
              transition={{ duration: reducedMotion ? 0 : 0.25 }}
              className="w-[86vw] sm:w-[72vw] max-w-[680px] shrink-0 snap-center"
            >
              <button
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
                className={`block w-full overflow-hidden rounded-[16px] border transition-colors ${
                  idx === activeIndex ? 'border-[#ff2d55]/65 shadow-[0_18px_40px_rgba(255,45,85,0.16)]' : 'border-white/12'
                }`}
              >
                <img
                  src={item.image}
                  alt={item.imageAlt[locale]}
                  width={1920}
                  height={1080}
                  className="block w-full aspect-video object-cover"
                />
              </button>
              <div className="mt-2.5 flex items-baseline justify-between text-[13px]">
                <span className="font-semibold text-white">{item.navLabel[locale]}</span>
                <span className="tabular-nums text-white/45">{item.metricPrimary}</span>
              </div>
            </motion.div>
          ))}
        </div>

        <div className="relative z-10 flex items-center justify-center gap-2.5">
          {SHOWCASE_STAGES.map((item, idx) => {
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
                className={`tabular-nums relative grid h-8 w-8 place-items-center rounded-full text-[12px] font-medium transition-colors ${
                  selected ? 'text-black font-semibold' : 'border border-white/12 bg-white/5 text-white/65'
                }`}
              >
                {selected && (
                  <motion.span
                    layoutId="mobile-stage-dot"
                    aria-hidden="true"
                    transition={{ type: 'spring', stiffness: 450, damping: 32 }}
                    className="absolute inset-0 rounded-full bg-[#f5f5f7]"
                  />
                )}
                <span className="relative z-10">{item.indexLabel}</span>
              </button>
            )
          })}
        </div>
      </div>
    </section>
  )
}
