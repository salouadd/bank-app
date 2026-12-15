import { useRef, useState } from 'react'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { ApiError } from '../../api/errors'
import { useAuth } from '../../auth/useAuth'
import { ErrorBanner } from '../../components/ErrorBanner'
import { FormField } from '../../components/FormField'
import { formatDate } from '../../lib/format'
import { getMyKycDocuments, uploadKycDocument } from './api'
import type { KycDocument } from './types'

const maxFileSize = 10 * 1024 * 1024
const documentSchema = z.object({
  documentType: z.enum(['PASSPORT', 'NATIONAL_ID', 'DRIVING_LICENSE']),
  documentNumber: z.string().trim().min(1, 'Le numéro du document est obligatoire.').max(100),
})
type DocumentFormValues = z.infer<typeof documentSchema>

const inputClass =
  'w-full rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none focus:border-cyan-300/70 focus:ring-2 focus:ring-cyan-300/15'
const statusClass: Record<KycDocument['verificationStatus'], string> = {
  PENDING: 'bg-amber-300/10 text-amber-200',
  VERIFIED: 'bg-emerald-300/10 text-emerald-200',
  REJECTED: 'bg-rose-300/10 text-rose-200',
}

export function KycPage() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const documentsQuery = useQuery({ queryKey: ['kyc-documents'], queryFn: getMyKycDocuments })
  const [file, setFile] = useState<File | null>(null)
  const [fileError, setFileError] = useState<string>()
  const fileInput = useRef<HTMLInputElement>(null)
  const form = useForm<DocumentFormValues>({
    resolver: zodResolver(documentSchema),
    defaultValues: { documentType: 'NATIONAL_ID', documentNumber: '' },
  })
  const mutation = useMutation({
    mutationFn: uploadKycDocument,
    onSuccess: async () => {
      form.reset()
      setFile(null)
      setFileError(undefined)
      if (fileInput.current) fileInput.current.value = ''
      await queryClient.invalidateQueries({ queryKey: ['kyc-documents'] })
    },
    onError: (error) => {
      if (error instanceof ApiError && error.fields?.documentNumber) {
        form.setError('documentNumber', { message: error.fields.documentNumber })
      }
    },
  })

  function submit(values: DocumentFormValues) {
    if (!file) {
      setFileError('Sélectionnez un document à envoyer.')
      return
    }

    const extension = file.name.toLowerCase().split('.').pop()
    const mimeExtensions: Record<string, string[]> = {
      'application/pdf': ['pdf'],
      'image/jpeg': ['jpg', 'jpeg'],
      'image/png': ['png'],
    }
    if (
      file.size === 0 ||
      file.size > maxFileSize ||
      !mimeExtensions[file.type]?.includes(extension ?? '')
    ) {
      setFileError('Le fichier doit être un PDF, JPEG ou PNG de 10 Mo maximum.')
      return
    }

    setFileError(undefined)
    mutation.mutate({ ...values, documentNumber: values.documentNumber.trim(), file })
  }

  return (
    <section>
      <p className="text-sm font-medium text-cyan-200">Vérification d’identité</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Mes documents KYC</h1>
      {user?.status !== 'ACTIVE' && (
        <p className="mt-4 max-w-3xl rounded-xl border border-amber-300/30 bg-amber-300/10 p-4 text-sm text-amber-100">
          Pour activer votre compte, envoyez une pièce d’identité. Un conseiller la vérifie, puis vous
          pourrez accéder à vos comptes et faire des virements. Une fois votre identité validée,
          déconnectez-vous puis reconnectez-vous.
        </p>
      )}
      <div className="mt-8 grid gap-8 lg:grid-cols-[1fr_0.85fr]">
        <div>
          {documentsQuery.isPending && (
            <p className="text-sm text-slate-400">Chargement de vos documents…</p>
          )}
          {documentsQuery.error && <ErrorBanner error={documentsQuery.error} />}
          {documentsQuery.data?.length === 0 && (
            <p className="rounded-xl border border-white/10 p-5 text-sm text-slate-400">
              Aucun document n’a été envoyé.
            </p>
          )}
          <div className="space-y-3">
            {documentsQuery.data?.map((item) => (
              <article
                className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-white/10 bg-white/[0.03] p-5"
                key={item.id}
              >
                <div>
                  <p className="font-medium">{documentTypeLabel[item.documentType]}</p>
                  <p className="mt-1 text-xs text-slate-400">
                    Document {item.documentNumberMasked} · {formatDate(item.submittedAt)}
                  </p>
                </div>
                <span
                  className={`rounded-full px-3 py-1 text-xs font-medium ${statusClass[item.verificationStatus]}`}
                >
                  {item.verificationStatus}
                </span>
              </article>
            ))}
          </div>
        </div>

        <form
          className="space-y-5 rounded-2xl border border-white/10 bg-white/[0.03] p-6"
          onSubmit={form.handleSubmit(submit)}
        >
          <div>
            <h2 className="text-lg font-semibold">Envoyer un document</h2>
            <p className="mt-1 text-sm text-slate-400">Fichiers PDF, JPEG ou PNG, jusqu’à 10 Mo.</p>
          </div>
          {mutation.error && <ErrorBanner error={mutation.error} />}
          <FormField
            error={form.formState.errors.documentType?.message}
            id="documentType"
            label="Type de document"
          >
            <select className={inputClass} id="documentType" {...form.register('documentType')}>
              <option value="NATIONAL_ID">Carte nationale d’identité</option>
              <option value="PASSPORT">Passeport</option>
              <option value="DRIVING_LICENSE">Permis de conduire</option>
            </select>
          </FormField>
          <FormField
            error={form.formState.errors.documentNumber?.message}
            id="documentNumber"
            label="Numéro du document"
          >
            <input
              className={inputClass}
              id="documentNumber"
              maxLength={100}
              {...form.register('documentNumber')}
            />
          </FormField>
          <FormField error={fileError} id="kyc-file" label="Fichier">
            <input
              accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
              className={inputClass}
              id="kyc-file"
              ref={fileInput}
              onChange={(event) => {
                setFile(event.target.files?.[0] ?? null)
                setFileError(undefined)
              }}
              type="file"
            />
          </FormField>
          <button
            className="inline-flex items-center justify-center rounded-xl bg-cyan-300 px-5 py-3 text-sm font-semibold text-slate-950 hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-60"
            disabled={mutation.isPending}
            type="submit"
          >
            {mutation.isPending ? 'Envoi…' : 'Envoyer le document'}
          </button>
        </form>
      </div>
    </section>
  )
}

const documentTypeLabel: Record<KycDocument['documentType'], string> = {
  DRIVING_LICENSE: 'Permis de conduire',
  NATIONAL_ID: 'Carte nationale d’identité',
  PASSPORT: 'Passeport',
}
