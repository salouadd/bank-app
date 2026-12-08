import { useCallback, useEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'
import { ArrowLeft, ArrowRight } from 'lucide-react'
import { FOCUS_RING } from './focusRing'
import { PhotoPlaceholder } from './PhotoPlaceholder'
import { usePrefersReducedMotion } from './usePrefersReducedMotion'

export type HeroSlideId = 'comptes' | 'transferts' | 'budget' | 'carte'

interface SlideTone {
  background: string
  /** Opacité du voile posé sur la photo floutée : assez forte pour garder le texte à ≥ 4,5:1. */
  veil: string
  title: string
  text: string
  button: string
}

interface HeroSlide {
  id: HeroSlideId
  title: string
  text: string
  href: string
  tone: SlideTone
}

// Couples de couleurs vérifiés en contraste AA (texte ≥ 4,5:1).
const TONES = {
  sable2: {
    background: 'bg-sable-2',
    veil: 'opacity-[0.85]',
    title: 'text-ink',
    text: 'text-ink-muted',
    button: 'bg-terre text-blanc hover:bg-ink',
  },
  terre: {
    background: 'bg-terre',
    veil: 'opacity-[0.93]', // blanc sur terre : 85 % ne suffit pas au-dessus d'une photo claire
    title: 'text-blanc',
    text: 'text-blanc',
    button: 'bg-blanc text-ink hover:bg-sable',
  },
  nuit: {
    background: 'bg-nuit',
    veil: 'opacity-[0.85]',
    title: 'text-sable',
    text: 'text-line',
    button: 'bg-terre-clair text-nuit hover:bg-sable',
  },
  sable: {
    background: 'bg-sable',
    veil: 'opacity-[0.85]',
    title: 'text-ink',
    text: 'text-ink-muted',
    button: 'bg-terre text-blanc hover:bg-ink',
  },
} satisfies Record<string, SlideTone>

const SLIDES: HeroSlide[] = [
  {
    id: 'comptes',
    title: 'Votre argent, bien géré.',
    text: 'Un compte en dirhams, en euros et en dollars, ouvert en ligne en trois étapes.',
    href: '#services',
    tone: TONES.sable2,
  },
  {
    id: 'transferts',
    title: 'De Paris à Casablanca, en un geste.',
    text: 'Envoyez à la famille depuis votre compte en euros, le montant en dirhams affiché avant de confirmer.',
    href: '#services',
    tone: TONES.terre,
  },
  {
    id: 'budget',
    title: 'Votre budget, enfin clair.',
    text: 'Vos dépenses rangées par poste, et une phrase simple pour savoir où vous en êtes du mois.',
    href: '#services',
    tone: TONES.nuit,
  },
  {
    id: 'carte',
    title: 'Une carte sous contrôle.',
    text: 'Bloquez-la, débloquez-la, fixez vos plafonds : tout se fait depuis l’application.',
    href: '#securite',
    tone: TONES.sable,
  },
]

const AUTOPLAY_MS = 5000
const SWIPE_MIN_PX = 50

interface HeroCarouselProps {
  /**
   * Visuel de droite de chaque diapositive (photo, illustration, composant). Une diapositive sans visuel
   * affiche un emplacement « Photo à venir ». Exemple : visuals={{ comptes: <img src={photo} alt="" … /> }}
   */
  visuals?: Partial<Record<HeroSlideId, ReactNode>>
  /**
   * Image (URL) affichée floutée en fond de toute la diapositive, sous un voile de la couleur de la
   * diapositive qui garde le texte lisible. En général, la même photo que le visuel.
   */
  backdrops?: Partial<Record<HeroSlideId, string>>
}

/**
 * Carrousel d'accueil : 4 diapositives, défilement automatique toutes les 5 s, en continu. Il ne s'arrête
 * qu'au survol, au focus clavier et quand l'onglet est caché.
 * Clavier : flèches gauche / droite. Mobile : glissement du doigt. Mouvements réduits : pas de défilement
 * automatique ni de transition.
 */
export function HeroCarousel({ visuals = {}, backdrops = {} }: HeroCarouselProps) {
  const count = SLIDES.length
  const reducedMotion = usePrefersReducedMotion()
  const [index, setIndex] = useState(0)
  const [hovered, setHovered] = useState(false)
  const [keyboardFocus, setKeyboardFocus] = useState(false)
  const [pageHidden, setPageHidden] = useState(
    () => typeof document !== 'undefined' && document.visibilityState === 'hidden',
  )
  const slideRefs = useRef<(HTMLDivElement | null)[]>([])
  const touchStart = useRef<{ x: number; y: number } | null>(null)

  const autoplay = !reducedMotion && !hovered && !keyboardFocus && !pageHidden

  const goTo = useCallback((next: number) => setIndex(((next % count) + count) % count), [count])
  const previous = () => goTo(index - 1)
  const next = () => goTo(index + 1)

  // Défilement automatique ; « index » dans les dépendances : une navigation manuelle relance les 5 s.
  useEffect(() => {
    if (!autoplay) return
    const timer = window.setInterval(
      () => setIndex((current) => (current + 1) % count),
      AUTOPLAY_MS,
    )
    return () => window.clearInterval(timer)
  }, [autoplay, count, index])

  useEffect(() => {
    const onVisibility = () => setPageHidden(document.visibilityState === 'hidden')
    document.addEventListener('visibilitychange', onVisibility)
    return () => document.removeEventListener('visibilitychange', onVisibility)
  }, [])

  // Diapositives cachées : « inert » (ni focus ni clic). Si le focus était dans une diapositive qui
  // disparaît, on le reporte sur le bouton de la nouvelle, au lieu de le perdre en haut de la page.
  useEffect(() => {
    const slides = slideRefs.current
    const focused = document.activeElement
    const focusWasHidden = slides.some((slide, i) => i !== index && slide?.contains(focused))
    slides.forEach((slide, i) => {
      if (slide) slide.inert = i !== index
    })
    if (focusWasHidden) slides[index]?.querySelector<HTMLElement>('a, button')?.focus()
  }, [index])

  function onKeyDown(event: KeyboardEvent<HTMLElement>) {
    if (event.key === 'ArrowLeft') {
      event.preventDefault()
      previous()
    } else if (event.key === 'ArrowRight') {
      event.preventDefault()
      next()
    }
  }

  return (
    <section
      aria-label="Découvrir Tadbir"
      aria-roledescription="carrousel"
      className="relative bg-sable font-texte"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null))
          setKeyboardFocus(false)
      }}
      onFocus={(event) => setKeyboardFocus(isKeyboardFocus(event.target))}
      onKeyDown={onKeyDown}
      onPointerEnter={(event) => event.pointerType === 'mouse' && setHovered(true)}
      onPointerLeave={() => setHovered(false)}
    >
      <div
        className="touch-pan-y overflow-hidden"
        onTouchEnd={(event) => {
          const start = touchStart.current
          const touch = event.changedTouches[0]
          touchStart.current = null
          if (!start || !touch) return
          const dx = touch.clientX - start.x
          const dy = touch.clientY - start.y
          if (Math.abs(dx) >= SWIPE_MIN_PX && Math.abs(dx) > Math.abs(dy)) {
            if (dx < 0) next()
            else previous()
          }
        }}
        onTouchStart={(event) => {
          const touch = event.touches[0]
          touchStart.current = touch ? { x: touch.clientX, y: touch.clientY } : null
        }}
      >
        <div
          // Pendant le défilement automatique, on n'annonce pas chaque changement (APG « carousel »)
          aria-live={autoplay ? 'off' : 'polite'}
          className="flex transition-transform duration-[800ms] ease-carrousel motion-reduce:transition-none"
          style={{ transform: `translateX(-${index * 100}%)` }}
        >
          {SLIDES.map((slide, i) => {
            const Heading = i === 0 ? 'h1' : 'h2'
            const titleId = `hero-slide-${slide.id}-title`
            return (
              <div
                aria-hidden={i !== index}
                aria-label={`${i + 1} sur ${count}`}
                aria-roledescription="diapositive"
                className={`relative w-full shrink-0 overflow-hidden ${slide.tone.background}`}
                key={slide.id}
                ref={(element) => {
                  slideRefs.current[i] = element
                }}
                role="group"
              >
                {backdrops[slide.id] && (
                  <>
                    {/* Fond décoratif : photo agrandie (pour cacher les bords du flou) puis floutée */}
                    <img
                      alt=""
                      aria-hidden="true"
                      className="absolute inset-0 h-full w-full scale-110 object-cover blur-2xl"
                      decoding="async"
                      loading={i === 0 ? 'eager' : 'lazy'}
                      src={backdrops[slide.id]}
                    />
                    {/* Voile de la couleur de la diapositive : contraste AA du texte, même sur une photo claire */}
                    <div
                      aria-hidden="true"
                      className={`absolute inset-0 ${slide.tone.veil} ${slide.tone.background}`}
                    />
                  </>
                )}
                <div className="relative mx-auto grid min-h-[520px] max-w-6xl items-center gap-10 px-6 py-14 md:grid-cols-2 md:px-10">
                  <div>
                    <Heading
                      className={`font-titre text-4xl font-extrabold leading-[1.05] tracking-titre sm:text-5xl lg:text-6xl ${slide.tone.title}`}
                      id={titleId}
                    >
                      {slide.title}
                    </Heading>
                    <p className={`mt-5 max-w-md text-lg leading-relaxed ${slide.tone.text}`}>
                      {slide.text}
                    </p>
                    <a
                      aria-describedby={titleId}
                      className={`mt-8 inline-flex min-h-12 items-center rounded-full px-7 font-medium transition-colors ${slide.tone.button} ${FOCUS_RING}`}
                      href={slide.href}
                    >
                      En savoir plus
                    </a>
                  </div>
                  <div>{visuals[slide.id] ?? <PhotoPlaceholder />}</div>
                </div>
              </div>
            )
          })}
        </div>
      </div>

      <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 py-5 md:px-10">
        <div className="flex items-center gap-1">
          {SLIDES.map((slide, i) => (
            <button
              aria-current={i === index ? 'true' : undefined}
              aria-label={`Image ${i + 1} sur ${count}`}
              className={`flex h-11 min-w-11 items-center justify-center rounded-full ${FOCUS_RING}`}
              key={slide.id}
              onClick={() => goTo(i)}
              type="button"
            >
              <span
                aria-hidden="true"
                className={`block h-2.5 rounded-full transition-all duration-300 motion-reduce:transition-none ${
                  i === index ? 'w-9 bg-terre' : 'w-2.5 bg-ink-muted'
                }`}
              />
            </button>
          ))}
        </div>
        <div className="flex items-center gap-2">
          <ControlButton label="Diapositive précédente" onClick={previous}>
            <ArrowLeft aria-hidden="true" className="h-5 w-5" />
          </ControlButton>
          <ControlButton label="Diapositive suivante" onClick={next}>
            <ArrowRight aria-hidden="true" className="h-5 w-5" />
          </ControlButton>
        </div>
      </div>
    </section>
  )
}

function ControlButton({
  label,
  onClick,
  children,
}: {
  label: string
  onClick: () => void
  children: ReactNode
}) {
  return (
    <button
      aria-label={label}
      className={`flex h-12 w-12 items-center justify-center rounded-full border border-ink text-ink transition-colors hover:bg-sable-2 ${FOCUS_RING}`}
      onClick={onClick}
      title={label}
      type="button"
    >
      {children}
    </button>
  )
}

/** Focus venu du clavier (pas d'un clic) : seul celui-là met le défilement en pause. */
function isKeyboardFocus(target: EventTarget): boolean {
  try {
    return target instanceof Element && target.matches(':focus-visible')
  } catch {
    return true // navigateur sans :focus-visible : on reste prudent, on met en pause
  }
}
