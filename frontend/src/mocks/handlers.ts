import { http, HttpResponse } from 'msw'
import { apiKeys, applications, auditLogs, permissions, roles, users } from './data'

const ok = <T>(data: T) => HttpResponse.json({ code: 200, message: 'success', data })
const error = (code: number, detail: string) => HttpResponse.json({
  code,
  message: 'error',
  data: { detail, traceId: 'mock-trace-id', responseTime: '2026-08-21 04:00:00' },
})
const paginate = <T>(records: T[], url: URL) => {
  const current = Number(url.searchParams.get('page') || 1)
  const size = Number(url.searchParams.get('pageSize') || url.searchParams.get('size') || 10)
  return { records: records.slice((current - 1) * size, current * size), total: records.length, page: current, size }
}
const maskEmail = (email: string) => email.replace(/^(.{2}).*(@.*)$/, '$1***$2')
const backendApplication = (item: typeof applications[number]) => ({
  id: item.id,
  appCode: item.code,
  appName: item.name,
  description: item.description,
  status: item.status === 'ENABLED' ? 1 : 2,
  createTime: item.createdAt,
  updateTime: item.updatedAt,
  permissionSync: item.permissionSync,
})
const backendPermission = (item: typeof permissions[number]) => ({
  id: item.id,
  appId: item.appId,
  permissionCode: item.code,
  permissionName: item.name,
  module: item.module,
  description: item.description,
  catalogManaged: item.catalogManaged ?? true,
  catalogState: item.catalogState ?? 'ACTIVE',
  createTime: item.createdAt,
  updateTime: item.updatedAt,
})
let signedIn = false
let sessionAvatarBase64 = ''
let sessionDisplayName = '系统管理员'
let sessionGender: 0 | 1 | 2 = 0
let auditLoggingEnabled = true

export const handlers = [
  http.get('*/api/bff/session/csrf', () => ok({ token: 'mock-csrf-token' })),
  http.get('*/api/bff/session/captcha', () => ok({
    enabled: true,
    captchaId: crypto.randomUUID(),
    imageData: 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVQIHWP4z8DwHwAFgAI/ScL1aQAAAABJRU5ErkJggg==',
    expiresIn: 30,
  })),
  http.post('*/api/bff/session/login', async ({ request }) => {
    const body = await request.json() as { username: string; password: string; captchaId: string; captchaCode: string }
    if (body.captchaCode !== '2468') return error(40003, '验证码无效')
    if (!body.password) return error(40001, '参数校验失败')
    const user = { id: 'user-1', username: body.username, displayName: sessionDisplayName, avatarBase64: sessionAvatarBase64, appId: 'app-admin', appName: '权限管理中台', gender: sessionGender, roles: ['超级管理员'] }
    signedIn = true
    return ok({ status: 'SESSION_ESTABLISHED', user })
  }),
  http.get('*/api/bff/session/me', () => signedIn
    ? ok({ id: 'user-1', username: 'admin', displayName: sessionDisplayName, avatarBase64: sessionAvatarBase64, appId: 'app-admin', appName: '权限管理中台', gender: sessionGender, roles: ['超级管理员'] })
    : error(40101, '凭证无效或缺失')),
  http.put('*/api/bff/session/me', async ({ request }) => {
    const body = await request.json() as { displayName?: string; avatarBase64?: string; gender?: 0 | 1 | 2 }
    if (body.displayName !== undefined) sessionDisplayName = body.displayName
    if (body.avatarBase64 !== undefined) sessionAvatarBase64 = body.avatarBase64
    if (body.gender !== undefined) sessionGender = body.gender
    return ok(null)
  }),
  http.put('*/api/bff/session/password', async ({ request }) => {
    const body = await request.json() as { oldPassword?: string; newPassword?: string }
    if (!body.oldPassword) return error(40001, '当前密码不能为空')
    if (!body.newPassword || body.newPassword.length < 12 || body.newPassword.length > 64) return error(40002, '密码长度必须在 12 至 64 个字符之间')
    if (body.newPassword === body.oldPassword) return error(40002, '新密码不能与当前密码相同')
    signedIn = false
    return ok(null)
  }),
  http.post('*/api/bff/session/logout', () => { signedIn = false; return ok(null) }),

  http.get('*/api/admin/apps', ({ request }) => {
    const url = new URL(request.url)
    const name = url.searchParams.get('appName')?.toLowerCase()
    const code = url.searchParams.get('appCode')?.toLowerCase()
    const status = url.searchParams.get('status')
    const rows = applications.filter((item) => (!name || item.name.toLowerCase().includes(name))
      && (!code || item.code.toLowerCase().includes(code))
      && (!status || (item.status === 'ENABLED' ? '1' : '2') === status))
    return ok(paginate(rows.map(backendApplication), url))
  }),
  http.post('*/api/admin/apps', async ({ request }) => {
    const body = await request.json() as { appName: string; appCode: string; description?: string }
    const item = { id: `app-${Date.now()}`, name: body.appName, code: body.appCode.toUpperCase(), description: body.description || '', status: 'ENABLED' as const, createdAt: '2026-08-17 10:00:00', updatedAt: '2026-08-17 10:00:00', permissionSync: { status: 'NEVER' as const, permissionCount: 0, pendingRemovalCount: 0 } }
    applications.unshift(item)
    return ok(backendApplication(item))
  }),
  http.get('*/api/admin/apps/:id', ({ params }) => {
    const item = applications.find((value) => value.id === params.id)
    if (!item) return error(40401, '应用不存在')
    return ok(backendApplication(item))
  }),
  http.put('*/api/admin/apps/:id', async ({ params, request }) => {
    const item = applications.find((value) => value.id === params.id)
    if (!item) return error(40401, '应用不存在')
    const body = await request.json() as { appName?: string; description?: string }
    if (body.appName) item.name = body.appName
    if (body.description !== undefined) item.description = body.description
    item.updatedAt = '2026-08-20 10:00:00'
    return ok(backendApplication(item))
  }),
  http.put('*/api/admin/apps/:id/status', async ({ params, request }) => {
    const item = applications.find((value) => value.id === params.id)
    if (!item) return error(40401, '应用不存在')
    const body = await request.json() as { status: number }
    item.status = body.status === 1 ? 'ENABLED' : 'DISABLED'
    return ok(null)
  }),
  http.get('*/api/admin/apps/:id/permission-catalog', ({ params }) => {
    const item = applications.find((value) => value.id === params.id)
    if (!item) return error(40401, '应用不存在')
    return ok(item.permissionSync ?? { status: 'NEVER', permissionCount: 0, pendingRemovalCount: 0 })
  }),
  http.post('*/api/admin/apps/:id/permission-catalog/reprocess', ({ params }) => {
    const item = applications.find((value) => value.id === params.id)
    if (!item) return error(40401, '应用不存在')
    if (item.permissionSync?.lastSuccessAt) {
      item.permissionSync.status = 'SUCCESS'
      item.permissionSync.lastAttemptVersion = item.permissionSync.serviceVersion
      item.permissionSync.lastAttemptAt = '2026-08-20 10:00:00'
      item.permissionSync.lastSuccessAt = '2026-08-20 10:00:00'
      item.permissionSync.lastError = undefined
    }
    return ok({ serviceVersion: item.permissionSync?.serviceVersion })
  }),

  http.get('*/api/admin/apps/:appId/users', ({ params, request }) => {
    const url = new URL(request.url)
    const username = url.searchParams.get('username')?.toLowerCase()
    const status = url.searchParams.get('status')
    // 对齐真实后端：列表不返回头像、邮箱脱敏，需要全量字段时走详情接口
    const listed = users
      .filter((item) => item.appId === params.appId && (!username || item.username.includes(username)) && (!status || item.status === status))
      .map((item) => ({ ...item, avatarBase64: null, email: maskEmail(item.email) }))
    return ok(paginate(listed, url))
  }),
  http.get('*/api/admin/apps/:appId/users/:userId', ({ params }) => {
    const item = users.find((value) => value.id === params.userId && value.appId === params.appId)
    if (!item) return error(40401, '用户不存在')
    return ok(item)
  }),
  http.post('*/api/admin/apps/:appId/users', async ({ params, request }) => {
    const body = await request.json() as { username: string; displayName: string; avatarBase64?: string; email?: string; gender?: 0 | 1 | 2; status?: 'ENABLED' | 'DISABLED' | number }
    const status: 'ENABLED' | 'DISABLED' = body.status === 2 || body.status === 'DISABLED' ? 'DISABLED' : 'ENABLED'
    const app = applications.find((value) => value.id === params.appId)
    const item = { id: `user-${Date.now()}`, appId: String(params.appId), appName: app?.name ?? '', username: body.username.toLowerCase(), displayName: body.displayName, avatarBase64: body.avatarBase64 ?? '', email: body.email || '', gender: body.gender ?? 0, status, createdAt: '2026-08-17 10:00:00', updatedAt: '2026-08-17 10:00:00', roleIds: [] }
    users.unshift(item)
    return ok(item)
  }),
  http.get('*/api/admin/apps/:appId/users/:userId/roles', ({ params }) => {
    const item = users.find((value) => value.id === params.userId && value.appId === params.appId)
    if (!item) return error(40401, '用户不存在')
    return ok({ roles: roles.filter((role) => item.roleIds.includes(role.id)) })
  }),
  http.put('*/api/admin/apps/:appId/users/:userId/roles', async ({ params, request }) => {
    const body = await request.json() as { roleIds: string[] }
    const item = users.find((value) => value.id === params.userId && value.appId === params.appId)
    if (!item) return error(40401, '用户不存在')
    item.roleIds = body.roleIds.map(String)
    return ok(null)
  }),
  http.put('*/api/admin/apps/:appId/users/:userId/status', async ({ params, request }) => {
    const body = await request.json() as { status: 'ENABLED' | 'DISABLED' | number }
    const item = users.find((value) => value.id === params.userId && value.appId === params.appId)
    if (!item) return error(40401, '用户不存在')
    item.status = body.status === 2 || body.status === 'DISABLED' ? 'DISABLED' : 'ENABLED'
    return ok(null)
  }),
  http.put('*/api/admin/apps/:appId/users/:userId/password', () => {
    return ok(null)
  }),
  http.put('*/api/admin/apps/:appId/users/:userId', async ({ params, request }) => {
    const item = users.find((value) => value.id === params.userId && value.appId === params.appId)
    if (!item) return error(40401, '用户不存在')
    Object.assign(item, await request.json())
    return ok(item)
  }),
  http.delete('*/api/admin/apps/:appId/users/:userId', ({ params }) => {
    const index = users.findIndex((item) => item.id === params.userId && item.appId === params.appId)
    if (index >= 0) users.splice(index, 1)
    return ok(null)
  }),

  http.get('*/api/admin/audit-logs', ({ request }) => {
    const url = new URL(request.url)
    const eventId = url.searchParams.get('eventId')
    const traceId = url.searchParams.get('traceId')
    const appId = url.searchParams.get('appId')
    const eventType = url.searchParams.get('eventType')
    const actorType = url.searchParams.get('actorType')
    const targetType = url.searchParams.get('targetType')
    const result = url.searchParams.get('result')
    const requestIp = url.searchParams.get('requestIp')
    const requestMethod = url.searchParams.get('requestMethod')
    const expectedResult = result === '1' ? 'SUCCESS' : result === '2' ? 'FAILURE' : result
    return ok(paginate(auditLogs.filter((item) => (!eventId || item.eventId === eventId)
      && (!traceId || item.traceId === traceId)
      && (!appId || item.appId === appId)
      && (!eventType || item.eventType === Number(eventType))
      && (!actorType || (item.actorType === 'USER' ? 1 : item.actorType === 'SYSTEM' ? 2 : 3) === Number(actorType))
      && (!targetType || item.targetType === Number(targetType))
      && (!expectedResult || item.result === expectedResult)
      && (!requestIp || item.requestIp === requestIp)
      && (!requestMethod || item.method === requestMethod)), url))
  }),
  http.get('*/api/admin/audit-logs/settings', () => ok({ enabled: auditLoggingEnabled })),
  http.put('*/api/admin/audit-logs/settings', async ({ request }) => {
    const payload = await request.json() as { enabled?: unknown }
    if (typeof payload.enabled !== 'boolean') return error(40001, '审计日志开关不能为空')
    auditLoggingEnabled = payload.enabled
    return ok({ enabled: auditLoggingEnabled })
  }),
  http.get('*/api/admin/audit-logs/:id', ({ params }) => {
    const item = auditLogs.find((log) => log.id === params.id)
    if (!item) return error(40401, '审计日志不存在')
    return ok(item)
  }),

  http.get('*/api/admin/apps/:appId/api-keys', ({ params, request }) => {
    const url = new URL(request.url)
    const name = url.searchParams.get('name')?.toLowerCase()
    const status = url.searchParams.get('status')
    const expectedStatus = status === '1' ? 'ENABLED' : status === '2' ? 'DISABLED' : status
    return ok(paginate(apiKeys.filter((item) => item.appId === params.appId && (!name || item.name.toLowerCase().includes(name)) && (!expectedStatus || item.status === expectedStatus)), url))
  }),
  http.post('*/api/admin/apps/:appId/api-keys', async ({ params, request }) => {
    const body = await request.json() as { name: string; scopes: string[] }
    const id = `key-${Date.now()}`
    const item = { id, appId: String(params.appId), name: body.name, keyHint: `sk-live-****${id.slice(-4)}`, scopes: body.scopes, status: 'ENABLED' as const, createdAt: '2026-08-17 10:00:00', updatedAt: '2026-08-17 10:00:00' }
    apiKeys.unshift(item)
    return ok({ id, apiKey: `sk-live-${crypto.randomUUID().replaceAll('-', '')}`, keyHint: item.keyHint, status: 1, createdAt: item.createdAt })
  }),
  http.delete('*/api/admin/apps/:appId/api-keys/:keyId', ({ params }) => {
    const index = apiKeys.findIndex((value) => value.id === params.keyId && value.appId === params.appId)
    if (index >= 0) apiKeys.splice(index, 1)
    return ok(null)
  }),
  http.post('*/api/admin/apps/:appId/api-keys/:keyId/regenerate', ({ params }) => {
    const item = apiKeys.find((value) => value.id === params.keyId && value.appId === params.appId)
    if (!item) return error(40401, 'API Key 不存在')
    item.keyHint = `sk-live-****${crypto.randomUUID().slice(-4)}`
    item.status = 'ENABLED'
    item.updatedAt = '2026-08-21 15:40:00'
    return ok({ id: item.id, apiKey: `sk-live-${crypto.randomUUID().replaceAll('-', '')}`, keyHint: item.keyHint, status: 1, createdAt: item.createdAt })
  }),
  http.put('*/api/admin/apps/:appId/api-keys/:keyId/status', async ({ params, request }) => {
    const body = await request.json() as { status: number }
    const item = apiKeys.find((value) => value.id === params.keyId && value.appId === params.appId)
    if (!item) return error(40401, 'API Key 不存在')
    item.status = body.status === 1 ? 'ENABLED' : 'DISABLED'
    item.updatedAt = '2026-08-21 15:40:00'
    return ok(null)
  }),
  http.get('*/api/admin/apps/:appId/roles', ({ params, request }) => ok(paginate(roles.filter((item) => item.appId === params.appId), new URL(request.url)))),
  http.post('*/api/admin/apps/:appId/roles', async ({ params, request }) => {
    const body = await request.json() as { roleName: string; roleCode: string; description?: string }
    const item = { id: `role-${Date.now()}`, appId: String(params.appId), name: body.roleName, code: body.roleCode, description: body.description || '', permissionIds: [], createdAt: '2026-08-20 10:00:00', updatedAt: '2026-08-20 10:00:00' }
    roles.unshift(item)
    return ok(item)
  }),
  http.get('*/api/admin/apps/:appId/roles/:roleId/permissions', ({ params }) => {
    const role = roles.find((item) => item.id === params.roleId && item.appId === params.appId)
    if (!role) return error(40401, '角色不存在')
    return ok({ permissions: permissions.filter((item) => role.permissionIds.includes(item.id)).map(backendPermission) })
  }),
  http.put('*/api/admin/apps/:appId/roles/:roleId/permissions', async ({ params, request }) => {
    const role = roles.find((item) => item.id === params.roleId && item.appId === params.appId)
    if (!role) return error(40401, '角色不存在')
    const body = await request.json() as { permissionIds: Array<string | number> }
    role.permissionIds = body.permissionIds.map(String)
    return ok(null)
  }),
  http.get('*/api/admin/apps/:appId/permissions', ({ params, request }) => ok(paginate(
    permissions.filter((item) => item.appId === params.appId && (!new URL(request.url).searchParams.get('module') || item.module === new URL(request.url).searchParams.get('module'))).map(backendPermission),
    new URL(request.url),
  ))),
  http.post('*/api/admin/apps/:appId/permissions', async ({ params, request }) => {
    const body = await request.json() as { permissionName: string; permissionCode: string; module: string; description?: string }
    const item = { id: `p-${Date.now()}`, appId: String(params.appId), name: body.permissionName, code: body.permissionCode, module: body.module, description: body.description || '', createdAt: '2026-08-20 10:00:00', updatedAt: '2026-08-20 10:00:00' }
    permissions.unshift(item)
    return ok(backendPermission(item))
  }),
  http.put('*/api/admin/apps/:appId/permissions/:permissionId', async ({ params, request }) => {
    const item = permissions.find((value) => value.id === params.permissionId && value.appId === params.appId)
    if (!item) return error(40401, '权限不存在')
    const body = await request.json() as { permissionName?: string; permissionCode?: string; module?: string; description?: string }
    if (body.permissionName !== undefined) item.name = body.permissionName
    if (body.permissionCode !== undefined) item.code = body.permissionCode
    if (body.module !== undefined) item.module = body.module
    if (body.description !== undefined) item.description = body.description
    item.updatedAt = '2026-08-21 15:30:00'
    return ok(backendPermission(item))
  }),
  http.delete('*/api/admin/apps/:appId/permissions/:permissionId', ({ params }) => {
    const index = permissions.findIndex((item) => item.id === params.permissionId && item.appId === params.appId)
    if (index >= 0) permissions.splice(index, 1)
    return ok(null)
  }),
]
