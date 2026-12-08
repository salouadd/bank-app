/** Emplacement d'une photo pas encore fournie. À remplacer par une vraie image (voir HeroCarousel). */
export function PhotoPlaceholder({ className = '' }: { className?: string }) {
  return (
    <div
      className={`flex aspect-[4/3] w-full items-center justify-center rounded-3xl border border-dashed border-ink-muted/40 bg-sable-2 font-texte text-sm font-medium text-ink-muted ${className}`}
    >
      Photo à venir
    </div>
  )
}
