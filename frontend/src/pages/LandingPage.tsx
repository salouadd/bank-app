import '@fontsource-variable/bricolage-grotesque'
import '@fontsource-variable/geist'
import { Link } from 'react-router-dom'
import { BrandLogo } from '../components/BrandLogo'
import { MobileMenu } from '../components/MobileMenu'
import { HeroCarousel } from '../components/home/HeroCarousel'
import { heroPhotos, heroPhotoUrls } from '../components/home/heroPhotos'
import { RevealOnScroll } from '../components/home/RevealOnScroll'
import { ServicesMarquee } from '../components/home/ServicesMarquee'

const currencies = [
  { code: 'MAD', title: 'Dirham marocain', copy: 'Vos dépenses du quotidien, simplement.' },
  { code: 'EUR', title: 'Euro', copy: 'Un espace clair pour suivre vos opérations.' },
  { code: 'USD', title: 'Dollar américain', copy: 'Gardez une vue d’ensemble sur vos finances.' },
]

const benefits = [
  {
    title: 'Vos comptes au même endroit',
    copy: 'Consultez vos comptes et votre solde depuis un espace unique.',
  },
  {
    title: 'Un suivi sans détour',
    copy: 'Retrouvez vos opérations et l’état de vos virements en quelques instants.',
  },
  {
    title: 'Des démarches guidées',
    copy: 'Suivez les étapes utiles pour ouvrir et gérer votre espace bancaire.',
  },
  {
    title: 'Un coach à vos côtés',
    copy: 'Explorez des conseils pour mieux comprendre vos habitudes financières.',
  },
]

const LANDING_LINKS = [
  { href: '#services', label: 'Nos services' },
  { href: '#etapes', label: 'Comment ça marche' },
  { href: '#securite', label: 'Sécurité' },
  { href: '#questions', label: 'Questions' },
]

const steps = [
  { number: '1', title: 'Inscrivez-vous', copy: 'Créez votre espace avec vos informations.' },
  {
    number: '2',
    title: 'Photographiez votre CIN',
    copy: 'Envoyez une photo de votre carte d’identité pour la vérification.',
  },
  {
    number: '3',
    title: 'Recevez votre IBAN',
    copy: 'Une fois votre dossier validé, votre compte est prêt dans votre espace.',
  },
]

const HERO_PHOTOS = heroPhotos()
const HERO_BACKDROPS = heroPhotoUrls()

/** Retard d'entrée de chaque étape, pour qu'elles arrivent l'une après l'autre. */
const STEP_DELAYS_MS = [0, 150, 300]

const faqs = [
  {
    question: 'Comment créer un compte Tadbir ?',
    answer: 'Commencez par créer votre espace en ligne, puis suivez les étapes indiquées.',
  },
  {
    question: 'Puis-je suivre mes opérations en ligne ?',
    answer: 'Oui, vos comptes et opérations sont accessibles depuis votre espace client.',
  },
  {
    question: 'Comment contacter l’assistance ?',
    answer: 'Connectez-vous à votre espace pour retrouver les options d’aide disponibles.',
  },
]

export function LandingPage() {
  return (
    <div className="landing-page">
      <header className="landing-header">
        <Link aria-label="Tadbir, accueil" className="landing-brand" to="/">
          <BrandLogo className="h-6 w-auto" variant="dark" />
        </Link>
        <nav aria-label="Navigation principale" className="landing-nav">
          {LANDING_LINKS.map((link) => (
            <a href={link.href} key={link.href}>
              {link.label}
            </a>
          ))}
        </nav>
        <div className="landing-header-actions">
          <Link className="landing-login" to="/login">
            Se connecter
          </Link>
          <Link className="landing-button landing-button-small" to="/register">
            Ouvrir un compte
          </Link>
          {/* Sous 900 px, les liens et « Se connecter » passent dans ce menu (voir index.css) */}
          <MobileMenu
            buttonClassName="text-ink hover:bg-sable-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-terre-clair focus-visible:ring-offset-2 focus-visible:ring-offset-ink"
            hideFrom="min-[900px]:hidden"
            id="landing-menu"
            panelClassName="border-b border-line bg-sable px-5 pb-5 pt-2 font-texte shadow-lg"
          >
            <nav aria-label="Navigation principale, menu">
              <ul className="flex flex-col">
                {LANDING_LINKS.map((link) => (
                  <li key={link.href}>
                    <a
                      className="flex min-h-12 items-center rounded-xl px-4 text-base font-medium text-ink hover:bg-sable-2"
                      href={link.href}
                    >
                      {link.label}
                    </a>
                  </li>
                ))}
              </ul>
              <Link
                className="mt-3 flex min-h-12 items-center justify-center rounded-full border border-ink text-base font-medium text-ink hover:bg-sable-2"
                to="/login"
              >
                Se connecter
              </Link>
            </nav>
          </MobileMenu>
        </div>
      </header>

      <main>
        {/* Photos : déposer comptes.jpg, transferts.jpg, budget.jpg, carte.jpg dans src/assets/home/ */}
        <HeroCarousel backdrops={HERO_BACKDROPS} visuals={HERO_PHOTOS} />

        <ServicesMarquee />

        <section className="landing-section landing-currencies" id="services">
          <div className="landing-section-heading">
            <p className="landing-eyebrow">Vos finances, sans frontières</p>
            <h2>Trois devises, un seul espace.</h2>
            <p>Une expérience conçue pour suivre vos finances avec plus de clarté.</p>
          </div>
          <div className="landing-currency-grid">
            {currencies.map((currency) => (
              <article className="landing-currency-card" key={currency.code}>
                <span className="landing-currency-code">{currency.code}</span>
                <h3>{currency.title}</h3>
                <p>{currency.copy}</p>
              </article>
            ))}
          </div>
        </section>

        <section className="landing-section landing-benefits">
          <div className="landing-section-heading">
            <p className="landing-eyebrow">Un quotidien plus simple</p>
            <h2>Ce que Tadbir fait pour vous</h2>
          </div>
          <div className="landing-benefit-grid">
            {benefits.map((benefit, index) => (
              <article className="landing-benefit" key={benefit.title}>
                <span aria-hidden="true" className="landing-benefit-icon">
                  {['↗', '⌁', '✓', '＋'][index]}
                </span>
                <div>
                  <h3>{benefit.title}</h3>
                  <p>{benefit.copy}</p>
                </div>
              </article>
            ))}
          </div>
        </section>

        <section className="landing-steps" id="etapes">
          <div className="landing-section-heading landing-section-heading-inverse">
            <p className="landing-eyebrow">C’est simple de commencer</p>
            <h2>Ouvrez votre espace en quelques étapes.</h2>
          </div>
          <div className="landing-step-grid">
            {steps.map((step, index) => (
              <RevealOnScroll delay={STEP_DELAYS_MS[index]} key={step.number}>
                <article className="landing-step">
                  <span>{step.number}</span>
                  <h3>{step.title}</h3>
                  <p>{step.copy}</p>
                </article>
              </RevealOnScroll>
            ))}
          </div>
          <Link className="landing-button" to="/register">
            Commencer maintenant <span aria-hidden="true">→</span>
          </Link>
        </section>

        <section className="landing-section landing-security" id="securite">
          <div>
            <p className="landing-eyebrow">La sécurité avant tout</p>
            <h2>Votre sécurité, sans détour.</h2>
            <p>
              Vos démarches et vos informations sont accessibles dans un espace conçu pour vous
              accompagner à chaque étape.
            </p>
          </div>
          <ul>
            <li>Connectez-vous à votre espace personnel.</li>
            <li>Vérifiez les détails avant de confirmer une opération.</li>
            <li>Suivez l’avancement de vos démarches en ligne.</li>
            <li>Retrouvez vos informations au même endroit.</li>
          </ul>
        </section>

        <section className="landing-section landing-pricing">
          <div className="landing-section-heading">
            <p className="landing-eyebrow">En toute transparence</p>
            <h2>Des tarifs lisibles</h2>
            <p>Les informations utiles sont présentées clairement pendant vos démarches.</p>
          </div>
          <div className="landing-pricing-grid">
            <article className="landing-price-card">
              <p className="landing-price-label">Au quotidien</p>
              <h3>L’essentiel</h3>
              <p>Retrouvez vos comptes et vos opérations dans un espace simple à utiliser.</p>
              <Link className="landing-outline-button" to="/register">
                Découvrir Tadbir
              </Link>
            </article>
            <article className="landing-price-card landing-price-card-dark">
              <p className="landing-price-label">Pour aller plus loin</p>
              <h3>Vos outils, au même endroit</h3>
              <p>Accédez aux services disponibles et suivez vos démarches en toute clarté.</p>
              <Link className="landing-button" to="/register">
                Créer mon espace
              </Link>
            </article>
          </div>
        </section>

        <section className="landing-section landing-faq" id="questions">
          <div className="landing-section-heading">
            <p className="landing-eyebrow">Besoin d’aide ?</p>
            <h2>Vos questions</h2>
          </div>
          <div className="landing-faq-list">
            {faqs.map((faq) => (
              <details key={faq.question}>
                <summary>{faq.question}</summary>
                <p>{faq.answer}</p>
              </details>
            ))}
          </div>
        </section>
      </main>

      <footer className="landing-footer">
        <div className="landing-footer-main">
          <Link aria-label="Tadbir, accueil" to="/">
            <BrandLogo className="h-5 w-auto" variant="light" />
          </Link>
          <nav aria-label="Liens de pied de page">
            <a href="#securite">Sécurité</a>
            <a href="#services">Nos services</a>
            <a href="#questions">Questions</a>
            <Link to="/login">Se connecter</Link>
          </nav>
        </div>
        <p>© {new Date().getFullYear()} Tadbir. Tous droits réservés.</p>
      </footer>
    </div>
  )
}
