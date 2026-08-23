export interface ApiResponse<T> { code: number; message: string; data: T }
export interface ErrorData { detail?: string; traceId?: string; responseTime?: string }
export interface PageData<T> { records: T[]; total: number; page: number; size: number }
export class ApiError extends Error {
  readonly code: number
  readonly traceId?: string
  readonly notificationSuppressed: boolean
  notified = false

  constructor(code: number, message: string, traceId?: string, notificationSuppressed = false) {
    super(message)
    this.code = code
    this.traceId = traceId
    this.notificationSuppressed = notificationSuppressed
  }
}
