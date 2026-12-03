import { useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/useAuth'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatDate } from '../../lib/format'
import { getNotifications } from './api'

export function NotificationsPage() {
  const { user } = useAuth()
  const notificationsQuery = useQuery({
    queryKey: ['notifications', user?.userId],
    queryFn: () => {
      if (!user?.userId) throw new Error('Identifiant utilisateur manquant.')
      return getNotifications(user.userId)
    },
    enabled: Boolean(user?.userId),
  })

  if (notificationsQuery.isPending) {
    return <p className="text-sm text-slate-400">Chargement des notifications…</p>
  }
  if (notificationsQuery.error) return <ErrorBanner error={notificationsQuery.error} />

  return (
    <section>
      <p className="text-sm font-medium text-cyan-200">Votre activité</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Notifications</h1>
      <div className="mt-8 space-y-3">
        {notificationsQuery.data.length === 0 ? (
          <p className="rounded-xl border border-white/10 p-5 text-sm text-slate-400">
            Vous n’avez aucune notification.
          </p>
        ) : (
          notificationsQuery.data.map((notification) => (
            <article
              className="flex flex-wrap items-start justify-between gap-4 rounded-xl border border-white/10 bg-white/[0.03] p-5"
              key={notification.id}
            >
              <div>
                <p className="leading-6">{notification.content}</p>
                <p className="mt-2 text-xs text-slate-400">
                  {notification.channel} · {formatDate(notification.createdAt)}
                </p>
              </div>
              <span className="rounded-full border border-white/10 px-2.5 py-1 text-xs text-slate-300">
                {notification.status}
              </span>
            </article>
          ))
        )}
      </div>
    </section>
  )
}
