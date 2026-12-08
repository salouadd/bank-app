import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { HeroCarousel } from './HeroCarousel'
import { RevealOnScroll } from './RevealOnScroll'
import { ServicesMarquee } from './ServicesMarquee'

function mockReducedMotion(reduce: boolean) {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: reduce && query.includes('reduce'),
    media: query,
    addEventListener: () => {},
    removeEventListener: () => {},
  }))
}

function slides() {
  return screen.getAllByRole('group', { hidden: true })
}

function visibleSlideLabel() {
  return slides()
    .find((slide) => slide.getAttribute('aria-hidden') === 'false')
    ?.getAttribute('aria-label')
}

beforeEach(() => mockReducedMotion(false))
afterEach(() => {
  cleanup()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('HeroCarousel', () => {
  it('exposes the carousel pattern to assistive technologies', () => {
    render(<HeroCarousel />)

    const carousel = screen.getByRole('region', { name: 'Découvrir Tadbir' })
    expect(carousel.getAttribute('aria-roledescription')).toBe('carrousel')
    expect(slides()).toHaveLength(4)
    expect(slides()[1]?.getAttribute('aria-roledescription')).toBe('diapositive')
    expect(slides().map((slide) => slide.getAttribute('aria-label'))).toEqual([
      '1 sur 4',
      '2 sur 4',
      '3 sur 4',
      '4 sur 4',
    ])
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Votre argent, bien géré.')
    expect(screen.getAllByText('Photo à venir', { exact: false })).toHaveLength(4)
  })

  it('hides inactive slides from assistive technologies and focus', () => {
    render(<HeroCarousel />)

    expect(slides().map((slide) => slide.getAttribute('aria-hidden'))).toEqual([
      'false',
      'true',
      'true',
      'true',
    ])
    expect((slides()[1] as HTMLElement & { inert: boolean }).inert).toBe(true)
    expect((slides()[0] as HTMLElement & { inert: boolean }).inert).toBe(false)
  })

  it('navigates with arrows, dots and the keyboard, wrapping around', () => {
    render(<HeroCarousel />)

    fireEvent.click(screen.getByRole('button', { name: 'Diapositive suivante' }))
    expect(visibleSlideLabel()).toBe('2 sur 4')
    expect(screen.getByRole('button', { name: 'Image 2 sur 4' }).getAttribute('aria-current')).toBe(
      'true',
    )
    expect(
      screen.getByRole('button', { name: 'Image 1 sur 4' }).getAttribute('aria-current'),
    ).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: 'Image 4 sur 4' }))
    expect(visibleSlideLabel()).toBe('4 sur 4')
    fireEvent.click(screen.getByRole('button', { name: 'Diapositive suivante' }))
    expect(visibleSlideLabel()).toBe('1 sur 4')
    fireEvent.click(screen.getByRole('button', { name: 'Diapositive précédente' }))
    expect(visibleSlideLabel()).toBe('4 sur 4')

    const carousel = screen.getByRole('region', { name: 'Découvrir Tadbir' })
    fireEvent.keyDown(carousel, { key: 'ArrowRight' })
    expect(visibleSlideLabel()).toBe('1 sur 4')
    fireEvent.keyDown(carousel, { key: 'ArrowLeft' })
    expect(visibleSlideLabel()).toBe('4 sur 4')
  })

  it('changes slide on a horizontal swipe, not on a vertical scroll', () => {
    render(<HeroCarousel />)
    const viewport = slides()[0]!.parentElement!.parentElement!

    fireEvent.touchStart(viewport, { touches: [{ clientX: 300, clientY: 100 }] })
    fireEvent.touchEnd(viewport, { changedTouches: [{ clientX: 290, clientY: 300 }] })
    expect(visibleSlideLabel()).toBe('1 sur 4')

    fireEvent.touchStart(viewport, { touches: [{ clientX: 300, clientY: 100 }] })
    fireEvent.touchEnd(viewport, { changedTouches: [{ clientX: 180, clientY: 110 }] })
    expect(visibleSlideLabel()).toBe('2 sur 4')
  })

  it('advances every 5 seconds, with no pause button', () => {
    vi.useFakeTimers()
    render(<HeroCarousel />)

    act(() => vi.advanceTimersByTime(5000))
    expect(visibleSlideLabel()).toBe('2 sur 4')
    act(() => vi.advanceTimersByTime(15000))
    expect(visibleSlideLabel()).toBe('1 sur 4')
    expect(screen.queryByRole('button', { name: /pause|reprendre/i })).toBeNull()
  })

  it('pauses while the mouse is over it and while the tab is hidden', () => {
    vi.useFakeTimers()
    render(<HeroCarousel />)
    const carousel = screen.getByRole('region', { name: 'Découvrir Tadbir' })

    fireEvent.pointerEnter(carousel, { pointerType: 'mouse' })
    act(() => vi.advanceTimersByTime(10000))
    expect(visibleSlideLabel()).toBe('1 sur 4')
    fireEvent.pointerLeave(carousel)

    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden')
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'))
    })
    act(() => vi.advanceTimersByTime(10000))
    expect(visibleSlideLabel()).toBe('1 sur 4')

    visibility.mockReturnValue('visible')
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'))
    })
    act(() => vi.advanceTimersByTime(5000))
    expect(visibleSlideLabel()).toBe('2 sur 4')
  })

  it('does not autoplay when the user prefers reduced motion', () => {
    mockReducedMotion(true)
    vi.useFakeTimers()
    render(<HeroCarousel />)

    act(() => vi.advanceTimersByTime(20000))
    expect(visibleSlideLabel()).toBe('1 sur 4')
  })

  it('renders the visuals it is given instead of the placeholder', () => {
    render(
      <HeroCarousel
        visuals={{ comptes: <img alt="Une cliente consulte son compte" src="/x.jpg" /> }}
      />,
    )

    expect(
      within(slides()[0]!).getByRole('img', { name: 'Une cliente consulte son compte' }),
    ).toBeTruthy()
    expect(screen.getAllByText('Photo à venir')).toHaveLength(3)
  })
})

describe('HeroCarousel backdrop', () => {
  it('blurs the photo behind the slide, hidden from assistive technologies', () => {
    const { container } = render(<HeroCarousel backdrops={{ carte: '/carte.jpg' }} />)

    const backdrop = container.querySelector('img[src="/carte.jpg"]')!
    expect(backdrop.getAttribute('alt')).toBe('')
    expect(backdrop.getAttribute('aria-hidden')).toBe('true')
    expect(backdrop.className).toContain('blur-2xl')
    expect(slides()[3]!.contains(backdrop)).toBe(true)
    expect(container.querySelectorAll('img')).toHaveLength(1)
  })
})

describe('ServicesMarquee', () => {
  it('reads the six services once and hides the looping copy', () => {
    render(<ServicesMarquee />)

    const lists = screen.getAllByRole('list', { hidden: true })
    expect(lists).toHaveLength(2)
    expect(lists[1]?.getAttribute('aria-hidden')).toBe('true')
    expect(screen.getAllByRole('listitem')).toHaveLength(6)
    expect(within(lists[0]!).getByText('Un IBAN par devise')).toBeTruthy()
  })

  it('scrolls forever, with no pause button', () => {
    render(<ServicesMarquee />)
    const track = screen.getAllByRole('list', { hidden: true })[0]!.parentElement!

    expect(track.className).toContain('animate-defile')
    expect(screen.queryByRole('button')).toBeNull()
  })
})

describe('RevealOnScroll', () => {
  it('reveals its content once it scrolls into view', () => {
    let callback: IntersectionObserverCallback = () => {}
    const disconnect = vi.fn()
    vi.stubGlobal(
      'IntersectionObserver',
      class {
        constructor(cb: IntersectionObserverCallback) {
          callback = cb
        }
        observe() {}
        disconnect = disconnect
      },
    )
    render(
      <RevealOnScroll delay={150}>
        <p>Étape</p>
      </RevealOnScroll>,
    )
    const wrapper = screen.getByText('Étape').parentElement!
    expect(wrapper.dataset.revealed).toBe('false')
    expect(wrapper.style.transitionDelay).toBe('150ms')

    act(() =>
      callback([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver),
    )
    expect(wrapper.dataset.revealed).toBe('true')
    expect(disconnect).toHaveBeenCalled()
  })

  it('shows content immediately when motion is reduced', () => {
    mockReducedMotion(true)
    render(
      <RevealOnScroll delay={300}>
        <p>Étape</p>
      </RevealOnScroll>,
    )
    const wrapper = screen.getByText('Étape').parentElement!
    expect(wrapper.dataset.revealed).toBe('true')
    expect(wrapper.style.transitionDelay).toBe('')
  })
})
