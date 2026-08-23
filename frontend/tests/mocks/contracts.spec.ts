import { afterAll, beforeAll, describe, expect, it } from 'vitest'
import { setupServer } from 'msw/node'
import { handlers } from '../../src/mocks/handlers'

const server = setupServer(...handlers)
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }))
afterAll(() => server.close())

describe('mock API contracts', () => {
  it('returns the unified paged user response', async () => {
    const response = await fetch('http://localhost/api/admin/apps/app-order/users?page=1&size=10')
    const body = await response.json()
    expect(body.code).toBe(200)
    expect(body.data.records).toHaveLength(5)
    expect(body.data.total).toBe(5)
    expect(body.data.records.every((user: Record<string, unknown>) => user.appId === 'app-order')).toBe(true)
  })

  it('filters applications by status', async () => {
    const response = await fetch('http://localhost/api/admin/apps?status=2')
    const body = await response.json()
    expect(body.data.records).toHaveLength(1)
    expect(body.data.records[0].appCode).toBe('DATA_PORTAL')
  })

  it('never returns an API key secret from list responses', async () => {
    const response = await fetch('http://localhost/api/admin/apps/app-order/api-keys')
    const body = await response.json()
    expect(body.data.records.every((record: Record<string, unknown>) => !('secret' in record))).toBe(true)
  })
})
