import { AxiosError, AxiosHeaders, type AxiosResponse } from 'axios'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { apiClient, configureApiAuth } from './client'

const originalAdapter = apiClient.defaults.adapter

afterEach(() => {
  apiClient.defaults.adapter = originalAdapter
  configureApiAuth(
    () => null,
    () => undefined,
  )
})

describe('apiClient', () => {
  it('adds the bearer token and a trace id without forwarding identity headers', async () => {
    configureApiAuth(
      () => 'signed-token',
      () => undefined,
    )
    let request: AxiosResponse['config'] | undefined
    apiClient.defaults.adapter = async (config) => {
      request = config
      return {
        config,
        data: { ok: true },
        headers: new AxiosHeaders(),
        status: 200,
        statusText: 'OK',
      }
    }

    await apiClient.get('/api/users/me', {
      headers: { 'X-User-Id': 'spoofed', 'X-User-Role': 'ROLE_ADMIN' },
    })

    expect(request?.headers.get('Authorization')).toBe('Bearer signed-token')
    expect(request?.headers.get('X-Trace-Id')).toMatch(/^[A-Za-z0-9-]{8,64}$/)
    expect(request?.headers.has('X-User-Id')).toBe(false)
    expect(request?.headers.has('X-User-Role')).toBe(false)
  })

  it('parses API errors and ends authenticated sessions on 401', async () => {
    const onUnauthorized = vi.fn()
    configureApiAuth(() => 'signed-token', onUnauthorized)
    apiClient.defaults.adapter = async (config) => {
      const response = {
        config,
        data: {
          code: 'UNAUTHORIZED',
          message: 'Expired',
          traceId: 'trace-12345678',
          fields: { email: 'Invalid' },
        },
        headers: new AxiosHeaders(),
        status: 401,
        statusText: 'Unauthorized',
      }
      throw new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, response)
    }

    await expect(apiClient.get('/api/users/me')).rejects.toMatchObject({
      status: 401,
      code: 'UNAUTHORIZED',
      traceId: 'trace-12345678',
      fields: { email: 'Invalid' },
    })
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })
})
