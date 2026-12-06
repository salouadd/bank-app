import axios from 'axios'
import { toApiError } from './errors'
import { authStorageKey } from '../auth/storage'
import { newUuid } from '../lib/uuid'

type UnauthorizedHandler = () => void

let accessTokenProvider: () => string | null = () => null
let unauthorizedHandler: UnauthorizedHandler = () => undefined

export const apiClient = axios.create({
  baseURL: '',
  timeout: 10_000,
})

export function configureApiAuth(
  getAccessToken: () => string | null,
  onUnauthorized: UnauthorizedHandler,
): void {
  accessTokenProvider = getAccessToken
  unauthorizedHandler = onUnauthorized
}

apiClient.interceptors.request.use((config) => {
  const token = accessTokenProvider() ?? sessionStorage.getItem(authStorageKey)
  if (token) config.headers.set('Authorization', `Bearer ${token}`)

  config.headers.delete('X-User-Id')
  config.headers.delete('X-User-Role')
  config.headers.set('X-Trace-Id', newUuid())
  return config
})

apiClient.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError = toApiError(error)
    if (apiError.status === 401 && axios.isAxiosError(error)) {
      const authorization = error.config?.headers?.get('Authorization')
      if (typeof authorization === 'string' && authorization.startsWith('Bearer ')) {
        unauthorizedHandler()
      }
    }
    return Promise.reject(apiError)
  },
)
