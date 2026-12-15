import { useEffect, useRef, useState } from 'react'
import { motion, useMotionValue, useReducedMotion, useSpring, useTransform } from 'motion/react'
import { ExternalLink, RotateCw, Undo2 } from 'lucide-react'
import {
  COMMUNITY_CARDS,
  COPY,
  DISCORD_INVITE_URL,
  KOFI_URL,
  REPO_SLUG,
  TRAKTEER_URL,
  type CommunityCardSpec,
  type Locale,
} from '../data/showcase'
import { QrCodeSvg } from './QrCodeSvg'

interface CommunityDeck3DProps {
  locale: Locale
}

function BrandEmblem({ id }: { id: CommunityCardSpec['id'] }) {
  const iconSize = 'h-[clamp(74px,5.6vw,104px)] w-[clamp(74px,5.6vw,104px)] drop-shadow-[0_12px_28px_rgba(0,0,0,0.55)]'

  switch (id) {
    case 'discord':
      return (
        <svg viewBox="0 0 24 24" className={`${iconSize} fill-[#8ea1ff]`} aria-hidden="true">
          <path d="M19.27 5.33C17.94 4.71 16.5 4.26 15 4a.09.09 0 0 0-.07.03c-.18.33-.39.76-.53 1.09a16.09 16.09 0 0 0-4.8 0c-.14-.34-.35-.76-.54-1.09-.01-.02-.04-.03-.07-.03-1.5.26-2.93.71-4.27 1.33-.01 0-.02.01-.03.02-2.72 4.07-3.47 8.03-3.1 11.95 0 .02.01.04.03.05 1.8 1.32 3.53 2.12 5.24 2.65.03.01.06 0 .07-.02.4-.55.76-1.13 1.07-1.74.02-.04 0-.08-.04-.09-.57-.22-1.11-.48-1.64-.78-.04-.02-.04-.08-.01-.11.11-.08.22-.17.33-.25.02-.02.05-.02.07-.01 3.44 1.57 7.15 1.57 10.55 0 .02-.01.05-.01.07.01.11.09.22.17.33.26.04.03.04.09-.01.11-.52.31-1.07.56-1.64.78-.04.01-.05.06-.04.09.32.61.68 1.19 1.07 1.74.03.01.06.02.09.01 1.72-.53 3.45-1.33 5.25-2.65.02-.01.03-.03.03-.05.44-4.53-.73-8.46-3.1-11.95-.01-.01-.02-.02-.04-.02zM8.52 14.91c-1.03 0-1.89-.95-1.89-2.12s.84-2.12 1.89-2.12c1.06 0 1.9.96 1.89 2.12 0 1.17-.84 2.12-1.89 2.12zm6.97 0c-1.03 0-1.89-.95-1.89-2.12s.84-2.12 1.89-2.12c1.06 0 1.9.96 1.89 2.12 0 1.17-.83 2.12-1.89 2.12z" />
        </svg>
      )
    case 'kofi':
      return (
        <svg viewBox="0 0 24 24" className={iconSize} aria-hidden="true">
          <path
            fill="#ff5c82"
            d="M3 6.2h12.8c1.1 0 1.9.85 1.9 1.95v.35h.7c1.95 0 3.35 1.4 3.35 3.25s-1.4 3.25-3.35 3.25h-.75c-.45 2.75-2.6 4.65-5.4 4.65H8.35C5.2 19.65 3 17.35 3 14.2V6.2zm14.7 6.95h.7c.75 0 1.3-.55 1.3-1.4s-.55-1.4-1.3-1.4h-.7v2.8z"
          />
          <path
            fill="#ffffff"
            d="M10.35 15.8s-3.15-2-3.15-4.05c0-1.15.95-2 2-2 .6 0 1.02.3 1.15.72.13-.42.55-.72 1.15-.72 1.05 0 2 .85 2 2 0 2.05-3.15 4.05-3.15 4.05z"
          />
        </svg>
      )
    case 'trakteer':
      return (
        <svg viewBox="0 0 24 24" className={iconSize} aria-hidden="true">
          <rect x="4" y="4.5" width="16" height="4.2" rx="2.1" fill="#ff6b78" />
          <path
            fill="#ffffff"
            d="M6.2 10h11.6l-1.25 8.5a2.1 2.1 0 0 1-2.08 1.8H9.53a2.1 2.1 0 0 1-2.08-1.8L6.2 10z"
          />
          <path
            fill="#c81e2d"
            d="M12 17.2s-2.4-1.55-2.4-3.1c0-.88.7-1.5 1.5-1.5.45 0 .78.22.9.55.12-.33.45-.55.9-.55.8 0 1.5.62 1.5 1.5 0 1.55-2.4 3.1-2.4 3.1z"
          />
        </svg>
      )
    case 'github':
      return (
        <svg viewBox="0 0 24 24" className={`${iconSize} fill-[#f5f5f7]`} aria-hidden="true">
          <path d="M12 .5C5.65.5.5 5.65.5 12c0 5.08 3.29 9.39 7.86 10.91.58.11.79-.25.79-.55v-2.14c-3.2.7-3.87-1.36-3.87-1.36-.52-1.33-1.28-1.69-1.28-1.69-1.05-.72.08-.7.08-.7 1.16.08 1.77 1.19 1.77 1.19 1.03 1.77 2.7 1.26 3.36.96.1-.75.4-1.26.73-1.55-2.55-.29-5.23-1.28-5.23-5.68 0-1.25.45-2.28 1.19-3.08-.12-.29-.52-1.46.11-3.04 0 0 .97-.31 3.16 1.18a10.9 10.9 0 0 1 5.76 0c2.19-1.49 3.16-1.18 3.16-1.18.63 1.58.23 2.75.11 3.04.74.8 1.19 1.83 1.19 3.08 0 4.41-2.69 5.39-5.25 5.67.41.36.78 1.06.78 2.14v3.17c0 .31.21.67.8.55A11.51 11.51 0 0 0 23.5 12C23.5 5.65 18.35.5 12 .5z" />
        </svg>
      )
  }
}

const EASE_OUT = [0.16, 1, 0.3, 1] as const

function FlipQrCard({
  card,
  index,
  locale,
  reducedMotion,
}: {
  card: CommunityCardSpec
  index: number
  locale: Locale
  reducedMotion: boolean
}) {
  const t = COPY[locale]
  const cardRef = useRef<HTMLElement>(null)
  const frontBtnRef = useRef<HTMLButtonElement>(null)
  const [hovered, setHovered] = useState(false)
  const [pinned, setPinned] = useState(false)
  const [isDragging, setIsDragging] = useState(false)
  const [elevatedZ, setElevatedZ] = useState(false)
  const settleTimerRef = useRef<number | null>(null)

  const dragOriginRef = useRef<{ x: number; y: number } | null>(null)
  const didDragRef = useRef(false)

  const isFlipped = hovered || pinned

  // Free 360-degree elastic pull physics + automatic spring return on release
  const rawDragX = useMotionValue(0)
  const rawDragY = useMotionValue(0)
  const dragSpring = { stiffness: 320, damping: 22, mass: 0.75 }
  const dragX = useSpring(rawDragX, dragSpring)
  const dragY = useSpring(rawDragY, dragSpring)
  const dragTiltY = useTransform(dragX, [-260, 0, 260], [-14, 0, 14])
  const dragTiltX = useTransform(dragY, [-260, 0, 260], [12, 0, -12])

  // Idle pointer hover micro-tilt when unflipped
  const rawHoverTiltX = useMotionValue(0)
  const rawHoverTiltY = useMotionValue(0)
  const hoverTiltX = useSpring(rawHoverTiltX, { stiffness: 220, damping: 24 })
  const hoverTiltY = useSpring(rawHoverTiltY, { stiffness: 220, damping: 24 })

  const activeRotateX = isDragging ? dragTiltX : isFlipped ? 0 : hoverTiltX
  const activeRotateY = isDragging ? dragTiltY : isFlipped ? 0 : hoverTiltY

  useEffect(() => {
    return () => {
      if (settleTimerRef.current) window.clearTimeout(settleTimerRef.current)
    }
  }, [])

  const unflip = (restoreFocus = false) => {
    setPinned(false)
    setHovered(false)
    if (restoreFocus) {
      window.setTimeout(() => frontBtnRef.current?.focus(), 60)
    }
  }

  const releaseDrag = () => {
    dragOriginRef.current = null
    rawDragX.set(0)
    rawDragY.set(0)
    if (isDragging) {
      setIsDragging(false)
      if (settleTimerRef.current) window.clearTimeout(settleTimerRef.current)
      settleTimerRef.current = window.setTimeout(() => {
        setElevatedZ(false)
        didDragRef.current = false
      }, 360)
    } else {
      window.setTimeout(() => {
        didDragRef.current = false
      }, 60)
    }
  }

  return (
    <motion.article
      ref={cardRef}
      initial={reducedMotion ? false : { opacity: 0, y: 26, rotateX: 12 }}
      whileInView={{ opacity: 1, y: 0, rotateX: 0 }}
      viewport={{ once: true, amount: 0.2 }}
      transition={{ duration: 0.45, delay: reducedMotion ? 0 : index * 0.06, ease: EASE_OUT }}
      onKeyDown={(e) => {
        if (e.key === 'Escape' && isFlipped) {
          e.preventDefault()
          unflip(true)
        }
      }}
      onPointerDown={(e) => {
        if (reducedMotion || (e.pointerType === 'mouse' && e.button !== 0)) return
        didDragRef.current = false
        dragOriginRef.current = { x: e.clientX, y: e.clientY }
        if (settleTimerRef.current) window.clearTimeout(settleTimerRef.current)
      }}
      onPointerMove={(e) => {
        if (reducedMotion) return
        if (dragOriginRef.current) {
          const dx = e.clientX - dragOriginRef.current.x
          const dy = e.clientY - dragOriginRef.current.y
          if (!didDragRef.current && Math.hypot(dx, dy) > 6) {
            didDragRef.current = true
            setIsDragging(true)
            setElevatedZ(true)
            try {
              e.currentTarget.setPointerCapture(e.pointerId)
            } catch {
              // Ignore capture errors on synthetic events
            }
          }
          if (didDragRef.current) {
            rawDragX.set(dx * 0.85)
            rawDragY.set(dy * 0.85)
            return
          }
        }
        if (e.pointerType === 'mouse' && cardRef.current) {
          if (isFlipped) {
            rawHoverTiltX.set(0)
            rawHoverTiltY.set(0)
            return
          }
          const rect = cardRef.current.getBoundingClientRect()
          const nx = Math.max(-1, Math.min(1, ((e.clientX - rect.left) / rect.width) * 2 - 1))
          const ny = Math.max(-1, Math.min(1, ((e.clientY - rect.top) / rect.height) * 2 - 1))
          rawHoverTiltY.set(nx * 5)
          rawHoverTiltX.set(-ny * 4)
        }
      }}
      onPointerUp={releaseDrag}
      onPointerCancel={releaseDrag}
      onPointerEnter={(e) => {
        if (e.pointerType === 'mouse') setHovered(true)
      }}
      onPointerLeave={(e) => {
        if (e.pointerType === 'mouse' && !dragOriginRef.current) setHovered(false)
        rawHoverTiltX.set(0)
        rawHoverTiltY.set(0)
      }}
      onClickCapture={(e) => {
        if (didDragRef.current) {
          e.preventDefault()
          e.stopPropagation()
        }
      }}
      style={{ perspective: '1200px', zIndex: elevatedZ ? 40 : 1 }}
      className={`relative h-[clamp(300px,24vw,350px)] w-full touch-pan-y select-none ${
        isDragging ? 'cursor-grabbing' : 'cursor-grab'
      }`}
    >
      <motion.div
        style={
          reducedMotion
            ? undefined
            : {
                x: dragX,
                y: dragY,
                z: isDragging ? 42 : 24,
                scale: isDragging ? 1.04 : 1,
                rotateX: activeRotateX,
                rotateY: activeRotateY,
                transformPerspective: 1200,
              }
        }
        className="relative h-full w-full preserve-3d"
      >
        <motion.div
          animate={reducedMotion ? undefined : { rotateY: isFlipped ? 180 : 0 }}
          transition={{ type: 'spring', stiffness: 250, damping: 25, mass: 0.9 }}
          className="relative h-full w-full preserve-3d"
        >
          {/* FRONT FACE: Dominant Illuminated Brand Emblem + Compact Label */}
          <div
            aria-hidden={isFlipped}
            style={
              reducedMotion
                ? {
                    opacity: isFlipped ? 0 : 1,
                    transition: 'opacity 0.2s ease',
                  }
                : { transform: 'translateZ(2px)' }
            }
            className={`absolute inset-0 backface-hidden overflow-hidden rounded-3xl border border-white/12 bg-[linear-gradient(155deg,#0c0e17_0%,#06070c_100%)] shadow-[0_24px_60px_rgba(0,0,0,0.65)] ${
              isFlipped ? 'pointer-events-none' : 'pointer-events-auto'
            }`}
          >
            <div
              aria-hidden="true"
              style={{ background: `radial-gradient(82% 72% at 50% 42%, ${card.glowColor}, transparent 72%)` }}
              className="pointer-events-none absolute inset-0"
            />

            <button
              ref={frontBtnRef}
              type="button"
              tabIndex={isFlipped ? -1 : 0}
              aria-expanded={isFlipped}
              aria-label={`${card.title} — ${card.backHint[locale]}`}
              onClick={() => {
                if (!didDragRef.current) setPinned(true)
              }}
              className={`relative z-10 flex h-full w-full flex-col items-center justify-center gap-4 p-6 text-center ${
                isDragging ? 'cursor-grabbing' : 'cursor-grab'
              }`}
            >
              <span
                aria-hidden="true"
                className="absolute top-4 right-4 grid h-8 w-8 place-items-center rounded-full border border-white/10 bg-white/[0.04] text-white/45"
              >
                <RotateCw className="h-3.5 w-3.5" />
              </span>

              <span className="transition-transform duration-300 group-hover:scale-105">
                <BrandEmblem id={card.id} />
              </span>

              <div className="pt-1">
                <h3 className="text-[clamp(1.25rem,1.38vw,1.5rem)] font-bold tracking-tight text-[#f5f5f7]">
                  {card.title}
                </h3>
                <p className="mt-0.5 text-[12.5px] font-medium text-white/48">{card.frontHint[locale]}</p>
              </div>
            </button>
          </div>

          {/* BACK FACE: Crisp Scannable QR Code + Direct Link */}
          <div
            aria-hidden={!isFlipped}
            style={
              reducedMotion
                ? {
                    opacity: isFlipped ? 1 : 0,
                    transition: 'opacity 0.2s ease',
                  }
                : { transform: 'rotateY(180deg) translateZ(2px)' }
            }
            className={`absolute inset-0 backface-hidden flex flex-col items-center justify-between overflow-hidden rounded-3xl border border-[#ff2d55]/35 bg-[#080a11] p-5 shadow-[0_28px_68px_rgba(0,0,0,0.8)] ${
              isFlipped ? 'pointer-events-auto' : 'pointer-events-none'
            }`}
          >
            <div
              aria-hidden="true"
              style={{ background: `radial-gradient(75% 60% at 50% 30%, ${card.glowColor}, transparent 74%)` }}
              className="pointer-events-none absolute inset-0"
            />

            <div className="relative z-10 flex w-full items-center justify-between">
              <span className={`text-[13px] font-bold ${card.accentText}`}>{card.title}</span>
              <button
                type="button"
                tabIndex={isFlipped ? 0 : -1}
                onClick={() => unflip(true)}
                aria-label={`${t.flipBack}: ${card.title}`}
                className="grid h-7 w-7 place-items-center rounded-full border border-white/12 bg-white/[0.06] text-white/70 transition-colors hover:bg-white/12 hover:text-white"
              >
                <Undo2 className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>

            <div className="relative z-10 rounded-2xl bg-white p-2.5 shadow-[0_14px_34px_rgba(0,0,0,0.48)]">
              <QrCodeSvg
                value={card.url}
                label={`QR code for ${card.title}`}
                className="h-[clamp(124px,9.5vw,152px)] w-[clamp(124px,9.5vw,152px)]"
              />
            </div>

            <div className="relative z-10 flex w-full items-center justify-between gap-2 pt-1">
              <div className="min-w-0">
                <div className="text-[11.5px] font-medium text-white/55">{card.backHint[locale]}</div>
                <div className="truncate text-[11px] font-mono text-white/40">{card.handle}</div>
              </div>
              <a
                href={card.url}
                target="_blank"
                rel="noopener noreferrer"
                tabIndex={isFlipped ? 0 : -1}
                draggable={false}
                className="inline-flex shrink-0 items-center gap-1 rounded-full bg-[#f5f5f7] px-3 py-1.5 text-[12px] font-semibold text-black transition-transform hover:bg-white active:scale-95"
              >
                <span>{card.actionLabel[locale]}</span>
                <ExternalLink className="h-3 w-3" aria-hidden="true" />
              </a>
            </div>
          </div>
        </motion.div>
      </motion.div>
    </motion.article>
  )
}

export function CommunityDeck3D({ locale }: CommunityDeck3DProps) {
  const t = COPY[locale]
  const reducedMotion = !!useReducedMotion()

  return (
    <section
      id="support"
      aria-labelledby="community-heading"
      className="relative scroll-mt-[clamp(4.5rem,9vh,6.5rem)] overflow-x-clip border-t border-white/10 bg-[#040508] px-[clamp(1.25rem,3.5vw,4.5rem)] pt-[clamp(4.25rem,8vh,6.5rem)] pb-[clamp(2.5rem,5vh,4rem)]"
    >
      <div className="mx-auto flex max-w-[min(91vw,1920px)] flex-col gap-[clamp(2.25rem,4.5vh,4rem)]">
        {/* Minimal Chapter Header */}
        <motion.div
          initial={reducedMotion ? false : { opacity: 0, y: 20 }}
          whileInView={{ opacity: 1, y: 0 }}
          viewport={{ once: true, amount: 0.25 }}
          transition={{ duration: 0.44, ease: EASE_OUT }}
          className="flex flex-col gap-2"
        >
          <h2
            id="community-heading"
            className="text-[clamp(2rem,3.2vw,3.6rem)] font-bold tracking-[-0.03em] text-[#f5f5f7]"
          >
            {t.communityHeading}
          </h2>
          <p className="max-w-[58ch] text-[clamp(14.5px,1vw,18px)] text-white/65">{t.communitySub}</p>
        </motion.div>

        {/* 4 Draggable 3D Flip QR Cards */}
        <div className="grid gap-[clamp(1.25rem,2vw,2.25rem)] sm:grid-cols-2 lg:grid-cols-4">
          {COMMUNITY_CARDS.map((card, idx) => (
            <FlipQrCard
              key={card.id}
              card={card}
              index={idx}
              locale={locale}
              reducedMotion={reducedMotion}
            />
          ))}
        </div>

        {/* Minimal Legal & Quick Links Footer */}
        <footer className="flex flex-col items-start justify-between gap-4 border-t border-white/10 pt-8 text-[clamp(12.5px,0.88vw,15px)] text-white/45 sm:flex-row sm:items-center">
          <p>{t.footerLicense}</p>
          <div className="flex flex-wrap items-center gap-[clamp(1rem,1.4vw,1.75rem)] text-white/70">
            <a href="./releases.html" className="transition-colors hover:text-white">
              {t.footerReleases}
            </a>
            <a href="./privacy.html" className="transition-colors hover:text-white">
              {t.footerPrivacy}
            </a>
            <a href="./terms.html" className="transition-colors hover:text-white">
              {t.footerTerms}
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
      </div>
    </section>
  )
}
