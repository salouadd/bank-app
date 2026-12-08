import { useEffect, useRef, useState, type MouseEvent, type ReactNode } from 'react'
import { useLocation } from 'react-router-dom'
import { Menu, X } from 'lucide-react'

interface MobileMenuProps {
  /** Identifiant du panneau (relié au bouton par aria-controls). */
  id: string
  /**
   * Classe qui masque le bouton ET le panneau sur grand écran, là où la navigation normale est visible
   * (ex. « lg:hidden »). Le parent doit être positionné (relative, sticky…) : le panneau s'ouvre sous lui.
   */
  hideFrom: string
  buttonClassName?: string
  panelClassName?: string
  children: ReactNode
}

/**
 * Menu « burger » pour petits écrans. Se ferme avec Échap (le focus revient au bouton), par un clic à
 * côté, en choisissant un lien, et à chaque changement de page.
 */
export function MobileMenu({
  id,
  hideFrom,
  buttonClassName = '',
  panelClassName = '',
  children,
}: MobileMenuProps) {
  const location = useLocation()
  // Ouvert « pour » une adresse donnée : changer de page (ou d'ancre) referme le menu sans effet à gérer.
  const [openFor, setOpenFor] = useState<string | null>(null)
  const open = openFor === location.key
  const buttonRef = useRef<HTMLButtonElement>(null)
  const panelRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpenFor(null)
        buttonRef.current?.focus()
      }
    }
    const onPointerDown = (event: PointerEvent) => {
      const target = event.target as Node
      if (!panelRef.current?.contains(target) && !buttonRef.current?.contains(target))
        setOpenFor(null)
    }
    document.addEventListener('keydown', onKeyDown)
    document.addEventListener('pointerdown', onPointerDown)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      document.removeEventListener('pointerdown', onPointerDown)
    }
  }, [open])

  function onPanelClick(event: MouseEvent<HTMLDivElement>) {
    if ((event.target as Element).closest('a')) setOpenFor(null)
  }

  return (
    <>
      <button
        aria-controls={id}
        aria-expanded={open}
        aria-label={open ? 'Fermer le menu' : 'Ouvrir le menu'}
        className={`inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full ${hideFrom} ${buttonClassName}`}
        onClick={() => setOpenFor(open ? null : location.key)}
        ref={buttonRef}
        type="button"
      >
        {open ? (
          <X aria-hidden="true" className="h-6 w-6" />
        ) : (
          <Menu aria-hidden="true" className="h-6 w-6" />
        )}
      </button>
      <div
        className={`absolute inset-x-0 top-full z-30 ${hideFrom} ${panelClassName}`}
        hidden={!open}
        id={id}
        onClick={onPanelClick}
        ref={panelRef}
      >
        {children}
      </div>
    </>
  )
}
