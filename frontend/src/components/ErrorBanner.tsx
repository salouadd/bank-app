import { useState } from 'react'
import { ApiError, getErrorMessage } from '../api/errors'

export function ErrorBanner({ error }: { error: unknown }) {
  const [copyState, setCopyState] = useState<'idle' | 'copied' | 'failed'>('idle')
  const apiError =
    error instanceof ApiError ? error : new ApiError(0, 'NETWORK_ERROR', 'La requête a échoué.')

  async function copyTraceId() {
    if (!apiError.traceId) return
    try {
      await navigator.clipboard.writeText(apiError.traceId)
      setCopyState('copied')
    } catch {
      setCopyState('failed')
    }
  }

  return (
    <div
      aria-live="polite"
      className="rounded-xl border border-rose-300/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-100"
      role="alert"
    >
      <p>{getErrorMessage(apiError)}</p>
      {apiError.traceId && (
        <button
          className="mt-2 text-xs text-rose-200 underline decoration-rose-200/50 underline-offset-2"
          onClick={copyTraceId}
          type="button"
        >
          Référence : {apiError.traceId}
          {copyState === 'copied'
            ? ' · Copiée'
            : copyState === 'failed'
              ? ' · Copie impossible'
              : ' · Copier'}
        </button>
      )}
    </div>
  )
}
