import { Link, Outlet } from 'react-router-dom'
import { BrandLogo } from '../components/BrandLogo'

export function AuthLayout() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-start bg-slate-100 px-4 py-8 sm:justify-center sm:px-6">
      <main className="w-full max-w-lg rounded-xl border border-slate-200 bg-white px-6 py-8 shadow-sm sm:px-10 sm:py-9">
        <Link aria-label="Tadbir, accueil" className="inline-flex items-center" to="/">
          <BrandLogo className="h-9 w-auto" />
        </Link>
        <Outlet />
      </main>
      <p className="mt-6 max-w-lg text-center text-xs leading-5 text-slate-500">
        ◈ &nbsp; Vérifiez l’adresse du site avant de saisir vos informations. Tadbir ne vous
        demandera jamais votre mot de passe par e-mail ou téléphone.
      </p>
    </div>
  )
}
