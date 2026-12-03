import { useTheme } from './useTheme'

// Bascule rapide clair/sombre dans l'en-tête (le choix « Système » se fait dans Paramètres)
export function ThemeToggle() {
  const { theme, setPreference } = useTheme()
  const next = theme === 'dark' ? 'light' : 'dark'
  const label = theme === 'dark' ? 'Passer en mode clair' : 'Passer en mode sombre'

  return (
    <button
      aria-label={label}
      className="grid size-9 place-items-center rounded-lg text-slate-600 transition hover:bg-slate-50"
      onClick={() => setPreference(next)}
      title={label}
      type="button"
    >
      {theme === 'dark' ? (
        <svg
          aria-hidden="true"
          className="size-[18px]"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          viewBox="0 0 24 24"
        >
          <circle cx="12" cy="12" r="4" />
          <path
            d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"
            strokeLinecap="round"
          />
        </svg>
      ) : (
        <svg
          aria-hidden="true"
          className="size-[18px]"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          viewBox="0 0 24 24"
        >
          <path d="M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5Z" strokeLinejoin="round" />
        </svg>
      )}
    </button>
  )
}
