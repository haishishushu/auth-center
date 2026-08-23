import { ElMessage } from 'element-plus'
import { ApiError } from '../types/api'

type NotifyType = 'success' | 'error' | 'warning'

function show(message: string, type: NotifyType) {
  ElMessage({
    message,
    type,
    showClose: true,
    grouping: true,
    duration: 3000,
  })
}

export const notify = {
  success: (message: string) => show(message, 'success'),
  error: (message: string) => show(message, 'error'),
  warning: (message: string) => show(message, 'warning'),
  /** 已由全局请求拦截器提示过的接口异常不重复弹出。 */
  apiError: (reason: unknown, fallback: string) => {
    if (reason instanceof ApiError && reason.notified) return
    show(reason instanceof Error ? reason.message : fallback, 'error')
  },
}
