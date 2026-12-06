import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { QrCode } from './QrCode'

afterEach(cleanup)

describe('QrCode', () => {
  it('draws an accessible black-on-white SVG without injected markup', () => {
    render(<QrCode label="QR de test" value="https://tadbir.example/app" />)

    const svg = screen.getByRole('img', { name: 'QR de test' })
    expect(svg.tagName.toLowerCase()).toBe('svg')
    expect(svg.querySelector('rect')?.getAttribute('fill')).toBe('#ffffff')
    expect(svg.querySelector('path')?.getAttribute('d')).toMatch(/^M\d+ \d+h1v1h-1z/)
    // 25 modules (version 2) + 2 × 4 de marge
    expect(svg.getAttribute('viewBox')).toBe('0 0 33 33')
  })

  it('changes when the value changes', () => {
    const { rerender } = render(<QrCode label="qr" value="https://a.example/app" />)
    const first = screen.getByRole('img').querySelector('path')?.getAttribute('d')
    rerender(<QrCode label="qr" value="https://b.example/app" />)
    expect(screen.getByRole('img').querySelector('path')?.getAttribute('d')).not.toBe(first)
  })
})
