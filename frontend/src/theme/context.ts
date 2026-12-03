import { createContext } from 'react'
import type { ThemePreference } from './theme'

export type ThemeContextValue = {
  preference: ThemePreference
  theme: 'light' | 'dark'
  setPreference: (preference: ThemePreference) => void
}

export const ThemeContext = createContext<ThemeContextValue | null>(null)
