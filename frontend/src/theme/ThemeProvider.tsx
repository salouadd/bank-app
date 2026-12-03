import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { ThemeContext } from './context'
import {
  applyTheme,
  readThemePreference,
  resolveTheme,
  themeStorageKey,
  type ThemePreference,
} from './theme'

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preference, setPreferenceState] = useState<ThemePreference>(readThemePreference)
  const [theme, setTheme] = useState(() => resolveTheme(preference))

  const setPreference = useCallback((next: ThemePreference) => {
    try {
      if (next === 'system') localStorage.removeItem(themeStorageKey)
      else localStorage.setItem(themeStorageKey, next)
    } catch {
      // stockage indisponible (navigation privée) : le choix vaut pour la session en cours
    }
    setPreferenceState(next)
  }, [])

  useEffect(() => {
    setTheme(resolveTheme(preference))
    if (preference !== 'system' || typeof window.matchMedia !== 'function') return
    // Mode Système : suit le changement de thème de l'OS en direct
    const media = window.matchMedia('(prefers-color-scheme: dark)')
    const onChange = () => setTheme(resolveTheme('system'))
    media.addEventListener('change', onChange)
    return () => media.removeEventListener('change', onChange)
  }, [preference])

  useEffect(() => applyTheme(theme), [theme])

  const value = useMemo(
    () => ({ preference, theme, setPreference }),
    [preference, theme, setPreference],
  )
  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>
}
