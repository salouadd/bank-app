import { afterEach, describe, expect, it, vi } from 'vitest'
import { isLoopbackUrl, publicBaseUrl } from './publicUrl'

afterEach(() => vi.unstubAllEnvs())

describe('public URL for other devices', () => {
  it('detects addresses that only work on this machine', () => {
    for (const url of [
      'http://localhost:5173',
      'http://127.0.0.1:3000',
      'http://[::1]:5173',
      'http://app.localhost',
    ])
      expect(isLoopbackUrl(url)).toBe(true)
    for (const url of ['http://192.168.1.116:5173', 'https://tadbir.example'])
      expect(isLoopbackUrl(url)).toBe(false)
  })

  it('prefers the configured public address', () => {
    vi.stubEnv('VITE_PUBLIC_BASE_URL', 'https://tadbir.example/')
    expect(publicBaseUrl()).toBe('https://tadbir.example')
  })

  it('falls back to the current page origin', () => {
    vi.stubEnv('VITE_PUBLIC_BASE_URL', '')
    expect(publicBaseUrl()).toBe(window.location.origin)
  })
})
