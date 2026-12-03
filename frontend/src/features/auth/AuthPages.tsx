import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { ApiError } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { FormField } from '../../components/FormField'
import { useAuth } from '../../auth/useAuth'
import { loginRequest, registerRequest } from './api'
import {
  loginSchema,
  registerSchema,
  type LoginFormValues,
  type RegisterFormValues,
} from './validation'

const inputClass =
  'w-full rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none transition placeholder:text-slate-500 focus:border-cyan-300/70 focus:ring-2 focus:ring-cyan-300/15'
const submitClass =
  'inline-flex w-full items-center justify-center rounded-lg bg-cyan-300 px-5 py-3.5 text-sm font-semibold text-white transition hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-60'

export function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { login } = useAuth()
  const state = location.state as { message?: string; from?: { pathname?: string } } | null
  const form = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  })
  const mutation = useMutation({
    mutationFn: loginRequest,
    onSuccess: (response) => {
      try {
        if (response.tokenType.toLowerCase() !== 'bearer') {
          throw new Error('Type de jeton de session inattendu.')
        }
        const user = login(response.accessToken)
        const home = user.role === 'ROLE_ADMIN' ? '/admin' : '/dashboard'
        navigate(state?.from?.pathname ?? home, { replace: true })
      } catch {
        form.setError('root', { message: 'La réponse de connexion est invalide. Réessayez.' })
      }
    },
    onError: (error) => {
      if (error instanceof ApiError && error.fields) {
        for (const [field, message] of Object.entries(error.fields)) {
          if (field === 'email' || field === 'password') form.setError(field, { message })
        }
      }
    },
  })

  return (
    <>
      <div className="mt-8">
        <p className="text-sm font-medium text-cyan-200">Bienvenue chez Tadbir</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Connexion</h1>
        <p className="mt-2 text-sm leading-6 text-slate-400">
          Connectez-vous pour accéder à votre espace bancaire.
        </p>
      </div>

      {state?.message && (
        <p className="mt-5 rounded-xl border border-cyan-300/20 bg-cyan-300/10 px-4 py-3 text-sm text-cyan-100">
          {state.message}
        </p>
      )}
      {mutation.error && (
        <div className="mt-5">
          <ErrorBanner error={mutation.error} />
        </div>
      )}
      {form.formState.errors.root && (
        <p className="mt-5 text-sm text-rose-300" role="alert">
          {form.formState.errors.root.message}
        </p>
      )}

      <form
        className="mt-7 space-y-5"
        onSubmit={form.handleSubmit((values) => mutation.mutate(values))}
      >
        <FormField error={form.formState.errors.email?.message} id="email" label="Adresse e-mail">
          <input
            autoComplete="email"
            className={inputClass}
            id="email"
            inputMode="email"
            type="email"
            {...form.register('email')}
          />
        </FormField>
        <FormField
          error={form.formState.errors.password?.message}
          id="password"
          label="Mot de passe"
        >
          <input
            autoComplete="current-password"
            className={inputClass}
            id="password"
            type="password"
            {...form.register('password')}
          />
        </FormField>
        <button className={submitClass} disabled={mutation.isPending} type="submit">
          {mutation.isPending ? 'Connexion…' : 'Se connecter'}
        </button>
      </form>

      <p className="mt-7 text-center text-sm text-slate-400">
        Pas encore client ?{' '}
        <Link className="font-medium text-cyan-200 hover:text-cyan-100" to="/register">
          Créer un compte
        </Link>
      </p>
    </>
  )
}

export function RegisterPage() {
  const navigate = useNavigate()
  const form = useForm<RegisterFormValues>({
    resolver: zodResolver(registerSchema),
    defaultValues: {
      email: '',
      password: '',
      firstName: '',
      lastName: '',
      dateOfBirth: '',
      address: '',
      phoneNumber: '',
    },
  })
  const mutation = useMutation({
    mutationFn: registerRequest,
    onSuccess: () =>
      navigate('/login', {
        replace: true,
        state: { message: 'Votre inscription est enregistrée. Vous pouvez vous connecter.' },
      }),
    onError: (error) => {
      if (error instanceof ApiError && error.fields) {
        for (const [field, message] of Object.entries(error.fields)) {
          if (
            field === 'email' ||
            field === 'password' ||
            field === 'firstName' ||
            field === 'lastName' ||
            field === 'dateOfBirth' ||
            field === 'address' ||
            field === 'phoneNumber'
          ) {
            form.setError(field, { message })
          }
        }
      }
    },
  })

  function submit(values: RegisterFormValues) {
    const details = {
      ...values,
      dateOfBirth: values.dateOfBirth || undefined,
      address: values.address || undefined,
      phoneNumber: values.phoneNumber || undefined,
    }
    mutation.mutate(details)
  }

  return (
    <>
      <div className="mt-8">
        <p className="text-sm font-medium text-cyan-200">Bienvenue chez Tadbir</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Créer un compte</h1>
        <p className="mt-2 text-sm leading-6 text-slate-400">
          Renseignez vos informations pour commencer.
        </p>
      </div>
      {mutation.error && (
        <div className="mt-5">
          <ErrorBanner error={mutation.error} />
        </div>
      )}
      <form className="mt-7 space-y-4" onSubmit={form.handleSubmit(submit)}>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <FormField error={form.formState.errors.firstName?.message} id="firstName" label="Prénom">
            <input
              autoComplete="given-name"
              className={inputClass}
              id="firstName"
              {...form.register('firstName')}
            />
          </FormField>
          <FormField error={form.formState.errors.lastName?.message} id="lastName" label="Nom">
            <input
              autoComplete="family-name"
              className={inputClass}
              id="lastName"
              {...form.register('lastName')}
            />
          </FormField>
        </div>
        <FormField error={form.formState.errors.email?.message} id="email" label="Adresse e-mail">
          <input
            autoComplete="email"
            className={inputClass}
            id="email"
            type="email"
            {...form.register('email')}
          />
        </FormField>
        <FormField
          error={form.formState.errors.password?.message}
          id="password"
          label="Mot de passe"
        >
          <input
            autoComplete="new-password"
            className={inputClass}
            id="password"
            type="password"
            {...form.register('password')}
          />
        </FormField>
        <FormField
          error={form.formState.errors.dateOfBirth?.message}
          id="dateOfBirth"
          label="Date de naissance (facultative)"
        >
          <input
            autoComplete="bday"
            className={inputClass}
            id="dateOfBirth"
            type="date"
            {...form.register('dateOfBirth')}
          />
        </FormField>
        <FormField
          error={form.formState.errors.address?.message}
          id="address"
          label="Adresse (facultative)"
        >
          <input
            autoComplete="street-address"
            className={inputClass}
            id="address"
            {...form.register('address')}
          />
        </FormField>
        <FormField
          error={form.formState.errors.phoneNumber?.message}
          id="phoneNumber"
          label="Téléphone (facultatif)"
        >
          <input
            autoComplete="tel"
            className={inputClass}
            id="phoneNumber"
            type="tel"
            {...form.register('phoneNumber')}
          />
        </FormField>
        <button className={submitClass} disabled={mutation.isPending} type="submit">
          {mutation.isPending ? 'Création…' : 'Créer mon compte'}
        </button>
      </form>
      <p className="mt-6 text-center text-sm text-slate-400">
        Déjà client ?{' '}
        <Link className="font-medium text-cyan-200 hover:text-cyan-100" to="/login">
          Se connecter
        </Link>
      </p>
    </>
  )
}
