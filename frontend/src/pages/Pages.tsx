import { Link } from 'react-router-dom'

export function ForbiddenPage() {
  return (
    <section>
      <h1 className="text-3xl font-semibold">Accès refusé</h1>
      <p className="mt-3 text-slate-400">Vous n’avez pas les droits nécessaires pour cette page.</p>
      <Link className="mt-6 inline-block text-cyan-200 hover:text-cyan-100" to="/">
        Retour à l’accueil
      </Link>
    </section>
  )
}

export function NotFoundPage() {
  return (
    <section className="min-h-screen bg-slate-100 px-5 py-20 text-center text-slate-950">
      <h1 className="text-3xl font-semibold">Page introuvable</h1>
      <Link className="mt-6 inline-block text-cyan-200 hover:text-cyan-100" to="/">
        Retour à l’accueil
      </Link>
    </section>
  )
}
