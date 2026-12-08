import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { Link, MemoryRouter, Route, Routes } from 'react-router-dom'
import { MobileMenu } from './MobileMenu'

function renderMenu() {
  return render(
    <MemoryRouter initialEntries={['/']}>
      <header className="relative">
        <MobileMenu hideFrom="lg:hidden" id="menu">
          <nav aria-label="Menu mobile">
            <Link to="/comptes">Comptes</Link>
          </nav>
        </MobileMenu>
      </header>
      <Routes>
        <Route element={<p>Accueil</p>} path="/" />
        <Route element={<p>Page comptes</p>} path="/comptes" />
      </Routes>
      <button type="button">Ailleurs</button>
    </MemoryRouter>,
  )
}

const toggle = () => screen.getByRole('button', { name: /menu/ })
const panel = () => document.getElementById('menu')!

afterEach(cleanup)

describe('MobileMenu', () => {
  it('opens and closes with the burger button', () => {
    renderMenu()
    expect(toggle().getAttribute('aria-expanded')).toBe('false')
    expect(toggle().getAttribute('aria-controls')).toBe('menu')
    expect(panel().hidden).toBe(true)

    fireEvent.click(toggle())
    expect(toggle().getAttribute('aria-expanded')).toBe('true')
    expect(toggle().getAttribute('aria-label')).toBe('Fermer le menu')
    expect(panel().hidden).toBe(false)

    fireEvent.click(toggle())
    expect(panel().hidden).toBe(true)
  })

  it('closes on Escape and gives focus back to the button', () => {
    renderMenu()
    fireEvent.click(toggle())
    screen.getByRole('link', { name: 'Comptes' }).focus()

    fireEvent.keyDown(document, { key: 'Escape' })
    expect(panel().hidden).toBe(true)
    expect(document.activeElement).toBe(toggle())
  })

  it('closes when a link is chosen and the page changes', () => {
    renderMenu()
    fireEvent.click(toggle())
    fireEvent.click(screen.getByRole('link', { name: 'Comptes' }))

    expect(screen.getByText('Page comptes')).toBeTruthy()
    expect(panel().hidden).toBe(true)
  })

  it('closes on a click outside', () => {
    renderMenu()
    fireEvent.click(toggle())
    fireEvent.pointerDown(screen.getByRole('button', { name: 'Ailleurs' }))
    expect(panel().hidden).toBe(true)
  })
})
