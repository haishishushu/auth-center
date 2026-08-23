import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import router from '../../src/router'
import { useSessionStore } from '../../src/stores/session'

describe('navigation guard', () => {
  beforeEach(async () => {
    window.localStorage.clear()
    setActivePinia(createPinia())
    await router.replace('/login')
  })

  it('redirects anonymous users to login with the target route', async () => {
    await router.push('/apps/app-order/users')
    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/apps/app-order/users')
  })

  it('does not restore the session when opening the login page', async () => {
    const store = useSessionStore()
    const restore = vi.spyOn(store, 'restore')

    await router.replace('/login?source=test')

    expect(restore).not.toHaveBeenCalled()
  })

  it('allows authenticated users to open protected pages', async () => {
    const store = useSessionStore()
    store.setUser({ id: 'u1', username: 'admin', displayName: '管理员', appId: 'app-admin', appName: '权限管理中台', roles: ['超级管理员'] })
    await router.push('/apps/app-order/users')
    expect(router.currentRoute.value.path).toBe('/apps/app-order/users')
  })

  it('does not trust a persisted user when the backend session is unavailable', async () => {
    window.localStorage.setItem('auth-center.session-user', JSON.stringify({ id: 'u1', username: 'admin', displayName: '管理员', appId: 'app-admin', appName: '权限管理中台', roles: ['超级管理员'] }))
    setActivePinia(createPinia())

    await router.push('/apps/app-order/api-keys')

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/apps/app-order/api-keys')
  })
})
