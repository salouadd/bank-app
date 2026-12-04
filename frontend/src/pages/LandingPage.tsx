import { Link } from 'react-router-dom'
import { BrandLogo } from '../components/BrandLogo'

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

const steps = [
  { number: '1', title: 'Inscrivez-vous', copy: 'Créez votre espace avec vos informations.' },
  { number: '2', title: 'Complétez votre dossier', copy: 'Suivez les étapes de vérification.' },
  { number: '3', title: 'Retrouvez vos services', copy: 'Accédez à vos outils depuis votre espace.' },
]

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
          <a href="#services">Nos services</a>
          <a href="#etapes">Comment ça marche</a>
          <a href="#securite">Sécurité</a>
          <a href="#questions">Questions</a>
        </nav>
        <div className="landing-header-actions">
          <Link className="landing-login" to="/login">
            Se connecter
          </Link>
          <Link className="landing-button landing-button-small" to="/register">
            Ouvrir un compte
          </Link>
        </div>
      </header>

      <main>
        <section className="landing-hero">
          <div className="landing-hero-copy">
            <p className="landing-eyebrow">Votre banque, en toute simplicité</p>
            <h1>
              Votre argent,
              <br />
              bien géré.
            </h1>
            <p className="landing-lead">
              Gérez vos comptes, suivez vos opérations et avancez sereinement, depuis un espace
              pensé pour vous.
            </p>
            <div className="landing-hero-actions">
              <Link className="landing-button" to="/register">
                Ouvrir un compte <span aria-hidden="true">→</span>
              </Link>
              <a className="landing-text-link" href="#services">
                Découvrir Tadbir
              </a>
            </div>
            <p className="landing-small-note">Un espace clair pour vos finances, au quotidien.</p>
          </div>

          <div aria-label="Aperçu de l’espace bancaire Tadbir" className="landing-balance-card">
            <div className="landing-card-topline">
              <span className="landing-card-logo">tadbir</span>
              <span className="landing-card-menu" aria-hidden="true">
                •••
              </span>
            </div>
            <p className="landing-balance-label">Solde disponible</p>
            <p className="landing-balance-amount">8 250,50 <span>MAD</span></p>
            <span className="landing-card-action">Mon compte</span>
            <div className="landing-card-divider" />
            <div className="landing-card-transaction">
              <span>Courses du quotidien</span>
              <strong>− 240,00 MAD</strong>
            </div>
            <div className="landing-card-transaction">
              <span>Virement reçu</span>
              <strong>+ 1 500,00 MAD</strong>
            </div>
            <p className="landing-card-caption">Aperçu illustratif</p>
          </div>
        </section>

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
            {steps.map((step) => (
              <article className="landing-step" key={step.number}>
                <span>{step.number}</span>
                <h3>{step.title}</h3>
                <p>{step.copy}</p>
              </article>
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
