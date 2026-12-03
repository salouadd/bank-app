import { act, cleanup, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from './ThemeProvider'
import { ThemeToggle } from './ThemeToggle'
import { readThemePreference, resolveTheme, themeStorageKey } from './theme'

function mockSystemDark(dark: boolean) {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: dark && query.includes('dark'),
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
  }))
}

// Stockage en mémoire : Node récent masque le localStorage de jsdom
beforeEach(() => {
  const store = new Map<string, string>()
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => store.get(key) ?? null,
    setItem: (key: string, value: string) => void store.set(key, value),
    removeItem: (key: string) => void store.delete(key),
    clear: () => store.clear(),
  })
})

afterEach(() => {
  cleanup()
  document.documentElement.classList.remove('dark')
  vi.unstubAllGlobals()
})

describe('theme', () => {
  it('defaults to system and follows the OS setting', () => {
    mockSystemDark(true)
    expect(readThemePreference()).toBe('system')
    expect(resolveTheme('system')).toBe('dark')
    mockSystemDark(false)
    expect(resolveTheme('system')).toBe('light')
  })

  it('applies the stored preference on <html>', () => {
    mockSystemDark(false)
    localStorage.setItem(themeStorageKey, 'dark')
    render(
      <ThemeProvider>
        <p>contenu</p>
      </ThemeProvider>,
    )
    expect(document.documentElement.classList.contains('dark')).toBe(true)
  })

  it('toggles and remembers the choice', () => {
    mockSystemDark(false)
    render(
      <ThemeProvider>
        <ThemeToggle />
      </ThemeProvider>,
    )
    expect(document.documentElement.classList.contains('dark')).toBe(false)
    act(() => screen.getByRole('button', { name: 'Passer en mode sombre' }).click())
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(localStorage.getItem(themeStorageKey)).toBe('dark')
  })
})
