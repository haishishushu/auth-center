import axios from 'axios'
import type { ApiResponse } from '../types/api'
import { ApiError } from '../types/api'
import { resolveApiErrorContext, resolveTransportErrorMessage } from '../utils/api-error'
import { notify } from '../utils/notify'

declare module 'axios' {
  interface AxiosRequestConfig {
    /** 会话探测等静默请求失败时不显示顶部错误提示。 */
    skipErrorNotification?: boolean
  }
}

let redirectingToLogin = false

function readCookie(name: string) {
  return document.cookie.split('; ').find((item) => item.startsWith(`${name}=`))?.split('=')[1]
}

export const http = axios.create({ baseURL: '/api', withCredentials: true })
http.interceptors.request.use((config) => {
  const token = readCookie('XSRF-TOKEN')
  if (token) config.headers.set('X-XSRF-TOKEN', decodeURIComponent(token))
  return config
})
http.interceptors.response.use((response) => {
  const body = response.data as ApiResponse<unknown>
  if (body.code !== 200) {
    const error = resolveApiErrorContext(body, response.config)
    throw new ApiError(body.code, error.message, error.traceId, response.config.skipErrorNotification)
  }
  response.data = body.data
  return response
})
http.interceptors.response.use(undefined, (reason) => {
  const body = reason.response?.data as ApiResponse<unknown> | undefined
  const context = body?.code ? resolveApiErrorContext(body, reason.config) : undefined
  const error = reason instanceof ApiError
    ? reason
    : context
      ? new ApiError(body!.code, context.message, context.traceId, reason.config?.skipErrorNotification)
      : new ApiError(reason.response?.status ?? 0, resolveTransportErrorMessage(reason.response?.status),
        undefined, reason.config?.skipErrorNotification)
  if (!error.notificationSuppressed && !error.notified) {
    notify.error(error.message)
    error.notified = true
  }
  const unauthenticated = error.code === 40101 || error.code === 40102 || reason.response?.status === 401
  if (unauthenticated && window.location.pathname !== '/login' && !redirectingToLogin) {
    redirectingToLogin = true
    const redirect = `${window.location.pathname}${window.location.search}${window.location.hash}`
    window.location.replace(`/login?redirect=${encodeURIComponent(redirect)}`)
  }
  return Promise.reject(error)
})
