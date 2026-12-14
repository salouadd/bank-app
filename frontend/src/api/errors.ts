import axios from 'axios'

export type ApiErrorBody = {
  code?: unknown
  message?: unknown
  traceId?: unknown
  fields?: unknown
}

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly traceId?: string
  readonly fields?: Record<string, string>

  constructor(
    status: number,
    code: string,
    message: string,
    traceId?: string,
    fields?: Record<string, string>,
  ) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.traceId = traceId
    this.fields = fields
  }
}

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === 'object' && value !== null && !Array.isArray(value)

const parseFields = (value: unknown): Record<string, string> | undefined => {
  if (!isRecord(value)) return undefined

  const fields = Object.fromEntries(
    Object.entries(value).filter(
      (entry): entry is [string, string] => typeof entry[1] === 'string',
    ),
  )
  return Object.keys(fields).length > 0 ? fields : undefined
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error

  if (!axios.isAxiosError(error)) {
    return new ApiError(0, 'NETWORK_ERROR', 'La requête n’a pas pu aboutir.')
  }

  const body: ApiErrorBody = isRecord(error.response?.data) ? error.response.data : {}
  const status = error.response?.status ?? 0
  const statusCodes: Record<number, string> = {
    400: 'BAD_REQUEST',
    401: 'UNAUTHORIZED',
    403: 'FORBIDDEN',
    404: 'NOT_FOUND',
    409: 'CONFLICT',
    413: 'PAYLOAD_TOO_LARGE',
    415: 'UNSUPPORTED_MEDIA_TYPE',
    422: 'BUSINESS_RULE',
    429: 'TOO_MANY_REQUESTS',
    500: 'INTERNAL_ERROR',
    502: 'BAD_GATEWAY',
    503: 'SERVICE_UNAVAILABLE',
  }
  const code =
    typeof body.code === 'string' && body.code.length > 0
      ? body.code
      : (statusCodes[status] ?? 'NETWORK_ERROR')
  const headers = error.response?.headers
  const traceHeader =
    typeof headers?.get === 'function' ? headers.get('x-trace-id') : headers?.['x-trace-id']
  const configTrace =
    typeof error.config?.headers?.get === 'function'
      ? error.config.headers.get('X-Trace-Id')
      : error.config?.headers?.['X-Trace-Id']

  return new ApiError(
    status,
    code,
    typeof body.message === 'string' ? body.message : 'La requête n’a pas pu aboutir.',
    typeof body.traceId === 'string'
      ? body.traceId
      : typeof traceHeader === 'string'
        ? traceHeader
        : typeof configTrace === 'string'
          ? configTrace
          : undefined,
    parseFields(body.fields),
  )
}

const codeMessages: Record<string, string> = {
  ACCOUNT_NOT_ACTIVE: 'Ce compte bancaire n’est pas actif.',
  AI_CONSENT_REQUIRED: 'Votre consentement est nécessaire pour continuer.',
  BAD_REQUEST: 'La demande est invalide.',
  BAD_GATEWAY: 'Service momentanément indisponible.',
  BUSINESS_RULE: 'Cette opération dépasse une limite autorisée.',
  CONFLICT: 'Cette opération entre en conflit avec l’état actuel.',
  CURRENCY_MISMATCH: 'Les devises des comptes ne correspondent pas.',
  DATA_ERASURE_BLOCKED: 'La suppression des données ne peut pas être effectuée.',
  EMAIL_ALREADY_EXISTS: 'Cette adresse e-mail est déjà utilisée.',
  FORBIDDEN: 'Vous n’avez pas les droits nécessaires.',
  IDEMPOTENCY_CONFLICT: 'Cette opération est en conflit avec une demande précédente.',
  INSUFFICIENT_FUNDS: 'Solde insuffisant.',
  INTERNAL_ERROR: 'Une erreur est survenue. Réessayez plus tard.',
  INVALID_APK: 'Ce fichier APK a été refusé par le contrôle de sécurité.',
  NETWORK_ERROR: 'Service momentanément indisponible.',
  NOT_FOUND: 'La ressource demandée est introuvable.',
  PAYLOAD_TOO_LARGE: 'Le fichier ou la demande dépasse la taille maximale autorisée.',
  SCA_ATTEMPTS_EXCEEDED: 'Le nombre de tentatives de vérification est dépassé.',
  SCA_ENROLLMENT_REQUIRED:
    'Activez d’abord la double authentification dans les Paramètres (application d’authentification).',
  SCA_LOCKED: 'Trop de codes erronés : la validation est bloquée pendant 15 minutes.',
  SCA_CHALLENGE_EXPIRED: 'La vérification de sécurité a expiré.',
  SCA_VERIFICATION_FAILED:
    'Code incorrect ou déjà utilisé. Saisissez le code actuel de votre application.',
  SERVICE_UNAVAILABLE: 'Service momentanément indisponible.',
  TOO_MANY_REQUESTS: 'Trop de tentatives, réessayez dans une minute.',
  UNAUTHORIZED: 'Identifiants incorrects ou session expirée.',
  UNSUPPORTED_MEDIA_TYPE: 'Le format du fichier ou de la demande n’est pas accepté.',
  VALIDATION_ERROR: 'Vérifiez les informations saisies.',
}

export function getErrorMessage(error: ApiError): string {
  return codeMessages[error.code] ?? 'Une erreur est survenue. Réessayez plus tard.'
}
