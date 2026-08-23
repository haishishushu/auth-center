import { defineStore } from 'pinia'
import type { SessionUser } from '../types/models'
import { getSession } from '../api/auth'

export const useSessionStore = defineStore('session', {
  state: () => ({ user: null as SessionUser | null, initialized: false }),
  actions: {
    setUser(user: SessionUser | null) {
      this.user = user
      this.initialized = true
    },
    async restore() {
      try {
        this.user = await getSession()
      } catch {
        this.user = null
      } finally {
        this.initialized = true
      }
      return this.user
    },
  },
})
