import type { ReactNode } from 'react'
import type { HeroSlideId } from './HeroCarousel'

/**
 * Photos du carrousel, lues dans src/assets/home/ : déposer comptes.jpg, transferts.jpg, budget.jpg ou
 * carte.jpg (ou .jpeg, .png, .webp) suffit. Une photo absente laisse l'emplacement « Photo à venir ».
 */
const files = import.meta.glob<string>('../../assets/home/*.{jpg,jpeg,png,webp}', {
  eager: true,
  import: 'default',
})

/** Texte alternatif de chaque photo : à adapter si la photo montre autre chose. */
const ALT: Record<HeroSlideId, string> = {
  comptes: 'Une femme consulte ses comptes sur son téléphone, dans un salon lumineux',
  transferts: 'Un homme envoie de l’argent depuis son téléphone, dans un appartement',
  budget: 'Des mains tiennent un téléphone au-dessus d’une table, à côté d’un verre de thé',
  carte: 'Une main tient une carte bancaire à côté d’un téléphone',
}

function photoFor(id: HeroSlideId): string | undefined {
  const match = Object.entries(files).find(
    ([path]) =>
      path
        .split('/')
        .pop()
        ?.replace(/\.[^.]+$/, '')
        .toLowerCase() === id,
  )
  return match?.[1]
}

/** URL de chaque photo présente, pour le fond flouté des diapositives. */
export function heroPhotoUrls(): Partial<Record<HeroSlideId, string>> {
  const urls: Partial<Record<HeroSlideId, string>> = {}
  for (const id of Object.keys(ALT) as HeroSlideId[]) {
    const src = photoFor(id)
    if (src) urls[id] = src
  }
  return urls
}

export function heroPhotos(): Partial<Record<HeroSlideId, ReactNode>> {
  const visuals: Partial<Record<HeroSlideId, ReactNode>> = {}
  for (const id of Object.keys(ALT) as HeroSlideId[]) {
    const src = photoFor(id)
    if (src) {
      visuals[id] = (
        <img
          alt={ALT[id]}
          className="aspect-[4/3] w-full rounded-3xl object-cover"
          decoding="async"
          height={1200}
          loading={id === 'comptes' ? 'eager' : 'lazy'}
          src={src}
          width={1600}
        />
      )
    }
  }
  return visuals
}
