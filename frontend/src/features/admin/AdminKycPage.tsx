import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatDate } from '../../lib/format'
import type { KycDocument } from '../kyc/types'
import {
  getKycDocumentFile,
  getPendingKycDocuments,
  rejectKycDocument,
  verifyKycDocument,
} from './kycApi'

type Preview = {
  url: string
  contentType: string
  document: KycDocument
}

export function AdminKycPage() {
  const queryClient = useQueryClient()
  const pendingQuery = useQuery({
    queryKey: ['admin-pending-kyc'],
    queryFn: getPendingKycDocuments,
  })
  const [preview, setPreview] = useState<Preview | null>(null)
  const previewMutation = useMutation({
    mutationFn: getKycDocumentFile,
    onSuccess: (file, documentId) => {
      const document = pendingQuery.data?.find((item) => item.id === documentId)
      if (!document) return
      setPreview({
        url: URL.createObjectURL(file),
        contentType: file.type,
        document,
      })
    },
  })
  const verifyMutation = useMutation({
    mutationFn: verifyKycDocument,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin-pending-kyc'] }),
  })
  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => rejectKycDocument(id, reason),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin-pending-kyc'] }),
  })

  useEffect(() => {
    if (!preview) return
    return () => URL.revokeObjectURL(preview.url)
  }, [preview])

  function reject(document: KycDocument) {
    const reason = window.prompt('Motif du rejet (obligatoire, 1000 caractères maximum)')?.trim()
    if (!reason) return
    if (reason.length > 1000) {
      window.alert('Le motif ne peut pas dépasser 1000 caractères.')
      return
    }
    rejectMutation.mutate({ id: document.id, reason })
  }

  return (
    <section>
      <p className="text-sm font-medium text-amber-200">Administration</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Vérification KYC</h1>
      {pendingQuery.error && (
        <div className="mt-6">
          <ErrorBanner error={pendingQuery.error} />
        </div>
      )}
      {previewMutation.error && (
        <div className="mt-4">
          <ErrorBanner error={previewMutation.error} />
        </div>
      )}
      {(verifyMutation.error || rejectMutation.error) && (
        <div className="mt-4">
          <ErrorBanner error={verifyMutation.error ?? rejectMutation.error} />
        </div>
      )}
      {pendingQuery.isPending && <p className="mt-6 text-sm text-slate-400">Chargement…</p>}
      {pendingQuery.data?.length === 0 && (
        <p className="mt-6 rounded-xl border border-white/10 p-5 text-sm text-slate-400">
          Aucun document n’attend de vérification.
        </p>
      )}
      <div className="mt-6 space-y-3">
        {pendingQuery.data?.map((document) => (
          <article
            className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-white/10 bg-white/[0.03] p-5"
            key={document.id}
          >
            <div>
              <p className="font-medium">{kycTypeLabel[document.documentType]}</p>
              <p className="mt-1 text-xs text-slate-400">
                {document.userId} · {document.documentNumberMasked} ·{' '}
                {formatDate(document.submittedAt)}
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                className="rounded-xl border border-white/10 px-4 py-2.5 text-sm text-slate-200 hover:bg-white/5 disabled:opacity-60"
                disabled={previewMutation.isPending}
                onClick={() => previewMutation.mutate(document.id)}
                type="button"
              >
                {previewMutation.isPending && previewMutation.variables === document.id
                  ? 'Chargement…'
                  : 'Aperçu'}
              </button>
              <button
                className="rounded-xl bg-emerald-300/10 px-4 py-2.5 text-sm font-medium text-emerald-200 hover:bg-emerald-300/20 disabled:opacity-60"
                disabled={verifyMutation.isPending}
                onClick={() => {
                  if (window.confirm('Vérifier et approuver ce document ?'))
                    verifyMutation.mutate(document.id)
                }}
                type="button"
              >
                Vérifier
              </button>
              <button
                className="rounded-xl bg-rose-300/10 px-4 py-2.5 text-sm font-medium text-rose-200 hover:bg-rose-300/20 disabled:opacity-60"
                disabled={rejectMutation.isPending}
                onClick={() => reject(document)}
                type="button"
              >
                Rejeter
              </button>
            </div>
          </article>
        ))}
      </div>
      {preview && <KycPreview preview={preview} onClose={() => setPreview(null)} />}
    </section>
  )
}

function KycPreview({ preview, onClose }: { preview: Preview; onClose: () => void }) {
  return (
    <div
      aria-labelledby="kyc-preview-title"
      aria-modal="true"
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/90 p-4"
      role="dialog"
    >
      <section className="flex max-h-[90vh] w-full max-w-5xl flex-col rounded-2xl border border-white/10 bg-slate-900 p-5">
        <div className="flex items-center justify-between gap-3">
          <h2 className="font-semibold" id="kyc-preview-title">
            Aperçu · {kycTypeLabel[preview.document.documentType]}
          </h2>
          <button
            className="rounded-lg border border-white/10 px-3 py-2 text-sm"
            onClick={onClose}
            type="button"
          >
            Fermer
          </button>
        </div>
        {preview.contentType.startsWith('image/') ? (
          <img
            alt={`Document ${kycTypeLabel[preview.document.documentType]}`}
            className="mt-4 max-h-[75vh] w-full object-contain"
            src={preview.url}
          />
        ) : (
          <iframe
            className="mt-4 min-h-[70vh] w-full rounded-lg bg-white"
            sandbox=""
            src={preview.url}
            title={`Document ${kycTypeLabel[preview.document.documentType]}`}
          />
        )}
      </section>
    </div>
  )
}

const kycTypeLabel: Record<KycDocument['documentType'], string> = {
  DRIVING_LICENSE: 'Permis de conduire',
  NATIONAL_ID: 'Carte nationale d’identité',
  PASSPORT: 'Passeport',
}
