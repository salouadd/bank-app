import { useTheme } from '../theme/useTheme'

// Logo Tadbir : version foncée en mode clair, version claire en mode sombre (sauf variante imposée)
type BrandLogoProps = {
  variant?: 'auto' | 'dark' | 'light'
  className?: string
}

export function BrandLogo({ variant = 'auto', className = 'h-7 w-auto' }: BrandLogoProps) {
  const { theme } = useTheme()
  const ink = variant === 'auto' ? (theme === 'dark' ? 'light' : 'dark') : variant

  return (
    <img
      alt="Tadbir"
      className={className}
      height={319}
      src={ink === 'dark' ? '/tadbir-logo-dark.png' : '/tadbir-logo-light.png'}
      width={1531}
    />
  )
}
