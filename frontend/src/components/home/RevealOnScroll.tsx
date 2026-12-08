import { useEffect, useRef, useState, type ReactNode } from 'react'
import { usePrefersReducedMotion } from './usePrefersReducedMotion'

interface RevealOnScrollProps {
  children: ReactNode
  /** Retard en millisecondes, pour échelonner plusieurs blocs (0, 150, 300…). */
  delay?: number
  className?: string
}

/**
 * Fait entrer ses enfants en glissant depuis la gauche la première fois qu'ils apparaissent à l'écran
 * (20 % visibles). Une seule fois. Sans animation si l'utilisateur réduit les mouvements, ou si le
 * navigateur ne connaît pas IntersectionObserver : le contenu est alors affiché directement.
 */
export function RevealOnScroll({ children, delay = 0, className = '' }: RevealOnScrollProps) {
  const ref = useRef<HTMLDivElement>(null)
  const reducedMotion = usePrefersReducedMotion()
  const [revealed, setRevealed] = useState(false)
  const visible = revealed || reducedMotion

  useEffect(() => {
    const element = ref.current
    if (!element || visible) return
    if (typeof IntersectionObserver === 'undefined') {
      setRevealed(true)
      return
    }
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry?.isIntersecting) {
          setRevealed(true)
          observer.disconnect()
        }
      },
      { threshold: 0.2 },
    )
    observer.observe(element)
    return () => observer.disconnect()
  }, [visible])

  return (
    <div
      className={`transition-[opacity,transform] duration-700 ease-reveal motion-reduce:transition-none ${
        visible ? 'translate-x-0 opacity-100' : '-translate-x-20 opacity-0'
      } ${className}`}
      data-revealed={visible}
      ref={ref}
      style={delay && !reducedMotion ? { transitionDelay: `${delay}ms` } : undefined}
    >
      {children}
    </div>
  )
}
