import type { ReactNode } from 'react'
import { ArrowRight } from 'lucide-react'
import { FOCUS_RING } from './focusRing'

interface Service {
  title: string
  detail: string
  /** Fond et texte : couples vérifiés en contraste AA. */
  tone: string
  /** Petite illustration du service, en CSS (décorative : masquée aux lecteurs d'écran). */
  visual: ReactNode
}

/** EUR → MAD : un envoi d'un compte en euros vers des dirhams. */
const TransferVisual = (
  <div className="flex items-center gap-2 font-texte text-xs font-semibold">
    <span className="rounded-full border border-blanc/40 px-3 py-1.5">EUR</span>
    <span className="flex items-center">
      <span className="h-px w-8 bg-blanc/60" />
      <ArrowRight className="-ml-1 h-4 w-4" strokeWidth={2} />
    </span>
    <span className="rounded-full bg-blanc px-3 py-1.5 text-terre">MAD</span>
  </div>
)

/** Trois pastilles de devises en éventail. */
const CurrenciesVisual = (
  <div className="flex -space-x-3 font-titre text-sm font-bold">
    <span className="flex h-11 w-11 items-center justify-center rounded-full bg-terre text-blanc ring-4 ring-blanc">
      DH
    </span>
    <span className="flex h-11 w-11 items-center justify-center rounded-full bg-nuit text-sable ring-4 ring-blanc">
      €
    </span>
    <span className="flex h-11 w-11 items-center justify-center rounded-full bg-sable-2 text-ink ring-4 ring-blanc">
      $
    </span>
  </div>
)

/** Mini graphique de dépenses par poste, sans valeurs. */
const BUDGET_BARS = [45, 70, 35, 90, 55, 65]
const BudgetVisual = (
  <div className="flex h-12 items-end gap-1.5">
    {BUDGET_BARS.map((height, i) => (
      <span
        className={`w-3 rounded-full ${i === 3 ? 'bg-terre-clair' : 'bg-sable/25'}`}
        key={i}
        style={{ height: `${height}%` }}
      />
    ))}
  </div>
)

/** Mini carte et son interrupteur, en position « bloquée ». */
const CardVisual = (
  <div className="flex items-center gap-3">
    <span className="relative h-10 w-16 rounded-lg bg-terre shadow-sm">
      <span className="absolute left-2.5 top-2.5 h-2.5 w-3.5 rounded-sm bg-terre-clair" />
    </span>
    <span className="flex items-center gap-2 font-texte text-xs font-semibold">
      <span className="relative h-6 w-10 rounded-full bg-ink">
        <span className="absolute right-1 top-1 h-4 w-4 rounded-full bg-sable" />
      </span>
      Bloquée
    </span>
  </div>
)

/** Le chiffre lui-même, en grand : la promesse tient en un nombre. */
const OpeningVisual = (
  <p className="font-titre font-extrabold leading-none tracking-titre">
    <span className="text-5xl">3</span>
    <span className="ml-1 text-lg">étapes</span>
  </p>
)

/** Deux notifications empilées. */
const NotificationsVisual = (
  <div className="relative h-12 w-44">
    <span className="absolute inset-x-3 top-0 h-9 rounded-xl border border-line bg-sable-2" />
    <span className="absolute inset-x-0 top-3 flex h-9 items-center gap-2 rounded-xl border border-line bg-blanc px-3 shadow-sm">
      <span className="h-2 w-2 shrink-0 rounded-full bg-terre" />
      <span className="flex flex-1 flex-col gap-1">
        <span className="h-1.5 w-4/5 rounded-full bg-ink/70" />
        <span className="h-1.5 w-1/2 rounded-full bg-line" />
      </span>
    </span>
  </div>
)

const SERVICES: Service[] = [
  {
    title: 'Virements instantanés',
    detail: 'En quelques secondes',
    tone: 'bg-terre text-blanc',
    visual: TransferVisual,
  },
  {
    title: 'MAD · EUR · USD',
    detail: 'Un IBAN par devise',
    tone: 'border border-line bg-blanc text-ink',
    visual: CurrenciesVisual,
  },
  {
    title: 'Coach financier',
    detail: 'Votre budget, en clair',
    tone: 'bg-nuit text-sable',
    visual: BudgetVisual,
  },
  {
    title: 'Carte sous contrôle',
    detail: 'Bloquée en un geste',
    tone: 'bg-sable-2 text-ink',
    visual: CardVisual,
  },
  {
    title: 'Ouverture en ligne',
    detail: 'CIN, passeport ou permis',
    tone: 'bg-terre-clair text-nuit',
    visual: OpeningVisual,
  },
  {
    title: 'Notifications',
    detail: 'À chaque opération',
    tone: 'border border-line bg-blanc text-ink',
    visual: NotificationsVisual,
  },
]

function ServiceList({ duplicate = false }: { duplicate?: boolean }) {
  return (
    // pr-4 = même valeur que gap-4 : les deux copies font exactement la même largeur, la boucle est invisible
    <ul
      aria-hidden={duplicate || undefined}
      className={`flex shrink-0 gap-4 pr-4 ${duplicate ? 'motion-reduce:hidden' : ''}`}
    >
      {SERVICES.map(({ title, detail, tone, visual }) => (
        <li
          className={`flex h-[180px] w-[300px] shrink-0 flex-col justify-between rounded-3xl p-6 ${tone}`}
          key={title}
        >
          <div aria-hidden="true" className="flex h-12 items-center">
            {visual}
          </div>
          <div>
            <p className="font-titre text-xl font-bold tracking-titre">{title}</p>
            <p className="mt-1 font-texte text-sm opacity-90">{detail}</p>
          </div>
        </li>
      ))}
    </ul>
  )
}

/**
 * Bande de vignettes qui défile en continu, de droite à gauche. La liste est rendue deux fois (la copie
 * est masquée aux lecteurs d'écran) et le tout se décale de -50 % en boucle, sans fin. Pause au survol et au
 * focus clavier uniquement.
 * Mouvements réduits : bande immobile, défilable à la main.
 */
export function ServicesMarquee() {
  return (
    <section
      aria-labelledby="services-marquee-title"
      className="bg-sable py-12 font-texte text-ink"
    >
      <h2 className="sr-only" id="services-marquee-title">
        Nos services en bref
      </h2>
      <div
        aria-label="Nos services, bande défilante"
        className={`group overflow-hidden rounded-3xl [-webkit-mask-image:linear-gradient(to_right,transparent,#000_6%,#000_94%,transparent)] [mask-image:linear-gradient(to_right,transparent,#000_6%,#000_94%,transparent)] motion-reduce:overflow-x-auto motion-reduce:[-webkit-mask-image:none] motion-reduce:[mask-image:none] ${FOCUS_RING}`}
        role="region"
        // Focusable : au clavier, le focus met la bande en pause ; sans animation, on la fait défiler aux flèches
        tabIndex={0}
      >
        <div className="flex w-max animate-defile group-focus-within:[animation-play-state:paused] group-hover:[animation-play-state:paused] motion-reduce:animate-none">
          <ServiceList />
          <ServiceList duplicate />
        </div>
      </div>
    </section>
  )
}
