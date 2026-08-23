import type { ApiResponse, ErrorData } from '../types/api'

export interface ApiErrorContext {
  message: string
  traceId?: string
}

export interface ApiRequestContext {
  method?: string
  url?: string
}

/** 与后端全部对外业务错误码一一对应；仅在响应未携带 detail 时兜底。 */
export const businessErrorMessages: Record<number, string> = {
  40001: '提交内容不符合要求，请检查后重试',
  40002: '提交的数据格式不正确，请检查后重试',
  40003: '验证码错误或已过期，请点击图片刷新后重试',
  40004: '当前授权数量已达到上限，请减少后重试',
  40101: '登录状态已失效，请重新登录',
  40102: '登录状态已过期，请重新登录',
  40301: '当前账号没有权限执行此操作',
  40302: '当前应用已被停用，请联系管理员',
  40401: '未找到相关数据，可能已被删除',
  40901: '当前数据已变化，请刷新页面后重试',
  40902: '同一服务版本的权限目录内容不可变，请提升版本后重试',
  40903: '最近成功快照格式无效，请由业务服务重新上传权限目录',
  42901: '操作过于频繁，请稍后再试',
  50000: '系统暂时异常，请稍后重试',
}

const genericDetails = new Set([
  '参数校验失败',
  '请求体格式错误',
  '验证码无效',
  '授权数量超过上限',
  '登录凭证无效',
  '凭证无效',
  '凭证无效或缺失',
  'Token 无效或过期',
  '访问被拒绝',
  '业务应用已禁用',
  '资源不存在',
  '资源状态冲突',
  '请求频率超过限制',
  '系统内部错误',
])

function normalizePath(url?: string) {
  if (!url) return ''
  return url.split('?')[0]!.replace(/^\/api/, '')
}

function isMethod(context: ApiRequestContext | undefined, method: string) {
  return context?.method?.toUpperCase() === method
}

/**
 * 把后端通用错误码翻译成页面操作可理解的提示。
 * 后端返回了明确业务原因时优先保留，只有通用文案才按接口细化。
 */
function resolveOperationMessage(code: number, context?: ApiRequestContext) {
  const path = normalizePath(context?.url)

  if (code === 40101 && isMethod(context, 'POST') && path === '/bff/session/login') {
    return '账号或密码不正确'
  }
  if (code === 40301 && isMethod(context, 'POST') && path === '/bff/session/login') {
    return '登录页面已失效，请刷新页面后重试'
  }
  if ((code === 40101 || code === 40102) && /^\/bff\/session(?:\/|$)/.test(path)) {
    return '登录状态已失效，请重新登录'
  }
  if (code === 40901 && isMethod(context, 'POST') && /\/api-keys\/[^/]+\/regenerate$/.test(path)) {
    return '该 API Key 已被删除或已被其他管理员更新，请刷新列表后重试'
  }
  if (code === 40901 && isMethod(context, 'PUT') && /\/users\/[^/]+\/roles$/.test(path)) {
    return '该用户的角色已被其他管理员修改，请刷新后重新保存'
  }
  if (code === 40901 && isMethod(context, 'PUT') && /\/roles\/[^/]+\/permissions$/.test(path)) {
    return '该角色的权限已被其他管理员修改，请刷新后重新保存'
  }
  if (code === 40901 && isMethod(context, 'DELETE') && /\/roles\/[^/]+$/.test(path)) {
    return '该角色仍关联用户或权限，暂时不能删除'
  }
  if (code === 40901 && isMethod(context, 'DELETE') && /\/permissions\/[^/]+$/.test(path)) {
    return '该权限仍被角色引用，请先解除关联后再删除'
  }
  if (code === 40901 && isMethod(context, 'DELETE') && /^\/admin\/apps\/[^/]+$/.test(path)) {
    return '应用内仍存在用户、角色、权限或 API Key，暂时不能删除'
  }
  if (code === 40901 && isMethod(context, 'POST') && /\/users$/.test(path)) {
    return '当前应用中已存在相同用户名，请更换后重试'
  }
  if (code === 40901 && isMethod(context, 'POST') && /\/roles$/.test(path)) {
    return '当前应用中已存在相同角色编码，请更换后重试'
  }
  if (code === 40901 && (isMethod(context, 'POST') || isMethod(context, 'PUT')) && /\/permissions(?:\/[^/]+)?$/.test(path)) {
    return '当前应用中已存在相同权限标识，或权限状态已变化，请刷新后重试'
  }
  if (code === 40001 && /\/api-keys/.test(path)) {
    return 'API Key 名称、授权范围或状态不符合要求，请检查后重试'
  }
  if (code === 40001 && /\/users/.test(path)) {
    return '用户信息、密码或授权数据不符合要求，请检查后重试'
  }
  if (code === 40001 && /\/roles/.test(path)) {
    return '角色信息或权限配置不符合要求，请检查后重试'
  }
  if (code === 40001 && /\/permissions/.test(path)) {
    return '权限名称、标识或所属模块不符合要求，请检查后重试'
  }
  if (code === 40301 && /^\/admin\//.test(path)) {
    return '当前账号没有执行此管理操作的权限'
  }
  return undefined
}

function asErrorData(data: unknown): ErrorData | undefined {
  if (typeof data !== 'object' || data === null) return undefined
  return data as ErrorData
}

export function resolveApiErrorContext(body: ApiResponse<unknown>, context?: ApiRequestContext): ApiErrorContext {
  const data = asErrorData(body.data)
  const detail = data?.detail?.trim()
  const operationMessage = resolveOperationMessage(body.code, context)
  if (detail && !genericDetails.has(detail)) return { message: detail, traceId: data?.traceId }

  return {
    message: operationMessage ?? businessErrorMessages[body.code] ?? '请求失败，请稍后重试',
    traceId: data?.traceId,
  }
}

export function resolveTransportErrorMessage(status?: number): string {
  if (status === 401) return '登录状态已过期，请重新登录'
  if (status === 403) return '当前账号无权执行此操作'
  if (status === 404) return '请求的服务不存在'
  if (status !== undefined && status >= 500) return '服务暂时不可用，请稍后重试'
  return '网络连接失败，请确认服务已启动'
}
