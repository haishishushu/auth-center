import { http } from './client'
import type { PageData } from '../types/api'
import type { ApiKeyRecord, Application, AuditLog, AuditLoggingSettings, DashboardSummary, Permission, PermissionSyncState, Role, User } from '../types/models'

type BackendPage<T> = { items?: T[]; records?: T[]; page: number; pageSize?: number; size?: number; total: number }
type BackendUser = Omit<User, 'id' | 'appId' | 'appName' | 'avatarBase64' | 'email' | 'status' | 'createdAt' | 'updatedAt' | 'roleIds'> & { id: string | number; appId: string | number; appName?: string; avatarBase64?: string | null; email?: string | null; status: string | number; createTime?: string; createdAt?: string; updateTime?: string; updatedAt?: string }
type BackendRole = Omit<Role, 'id' | 'appId' | 'name' | 'code' | 'createdAt' | 'updatedAt' | 'permissionIds'> & { id: string | number; appId: string | number; roleName?: string; roleCode?: string; name?: string; code?: string; createTime?: string; createdAt?: string; updateTime?: string; updatedAt?: string }
type BackendApplication = { id: string | number; appCode: string; appName: string; description?: string; status: string | number; createTime?: string; createdAt?: string; updateTime?: string; updatedAt?: string; permissionSync?: PermissionSyncState }
type BackendPermission = { id: string | number; appId: string | number; permissionCode: string; permissionName: string; module: string; description?: string; catalogManaged?: boolean; catalogState?: 'ACTIVE' | 'PENDING_REMOVAL'; createTime?: string; createdAt?: string; updateTime?: string; updatedAt?: string }
type BackendApiKey = { id: string; name: string; keyHint: string; status: string | number; scopes: string[]; lastUsedAt?: string; createTime?: string; createdAt?: string; updateTime?: string; updatedAt?: string }
type BackendCreatedApiKey = { id: string; apiKey: string; keyHint: string; status: string | number; createdAt?: string; createTime?: string; updateTime?: string; updatedAt?: string }
type BackendAuditLog = { id: string; eventId: string; traceId: string; appId: string | number; eventType: string | number; actorType?: string | number; actorUserId?: string | number; actorName?: string; targetType: string | number; targetId: string; requestMethod?: string; requestPath?: string; requestIp?: string; method?: string; path?: string; result?: string | number; errorCode?: string | number; errorMessage?: string; beforeSnapshot?: unknown; afterSnapshot?: unknown; before?: unknown; after?: unknown; operationTime?: string }

function toPageData<T, R>(page: BackendPage<T>, map: (item: T) => R): PageData<R> {
  return { records: (page.records ?? page.items ?? []).map(map), total: page.total, page: page.page, size: page.size ?? page.pageSize ?? 20 }
}

function toUserStatus(status: string | number): User['status'] {
  return status === 1 || status === '1' || status === 'ENABLED' || status === 'ACTIVE' ? 'ENABLED' : 'DISABLED'
}

function toApiKeyStatus(status: string | number): ApiKeyRecord['status'] {
  if (status === 1 || status === '1' || status === 'ACTIVE' || status === 'ENABLED') return 'ENABLED'
  return 'DISABLED'
}

function toAuditResult(result?: string | number): AuditLog['result'] {
  if (result === 1 || result === '1' || result === 'SUCCESS') return 'SUCCESS'
  if (result === 3 || result === '3' || result === 'DENIED') return 'DENIED'
  return 'FAILURE'
}

function toActorType(actorType?: string | number): AuditLog['actorType'] {
  if (actorType === 1 || actorType === '1' || actorType === 'USER') return 'USER'
  if (actorType === 3 || actorType === '3' || actorType === 'APPLICATION') return 'APPLICATION'
  return 'SYSTEM'
}

function toUser(user: BackendUser): User {
  return { ...user, id: String(user.id), appId: String(user.appId), appName: user.appName ?? '', avatarBase64: user.avatarBase64 ?? '', email: user.email ?? '', gender: Number(user.gender ?? 0) as User['gender'], status: toUserStatus(user.status), createdAt: user.createdAt ?? user.createTime ?? '', updatedAt: user.updatedAt ?? user.updateTime ?? '', roleIds: [] }
}

function toRole(role: BackendRole): Role {
  return { ...role, id: String(role.id), appId: String(role.appId), name: role.name ?? role.roleName ?? '', code: role.code ?? role.roleCode ?? '', createdAt: role.createdAt ?? role.createTime ?? '', updatedAt: role.updatedAt ?? role.updateTime ?? '', permissionIds: [] }
}

function toApplication(app: BackendApplication): Application {
  return { id: String(app.id), name: app.appName, code: app.appCode, description: app.description ?? '', status: toUserStatus(app.status), reserved: app.appCode === 'AUTH_CENTER_ADMIN', createdAt: app.createdAt ?? app.createTime ?? '', updatedAt: app.updatedAt ?? app.updateTime ?? '', permissionSync: app.permissionSync }
}

function toPermission(permission: BackendPermission): Permission {
  return { id: String(permission.id), appId: String(permission.appId), name: permission.permissionName, code: permission.permissionCode, module: permission.module, description: permission.description ?? '', catalogManaged: permission.catalogManaged, catalogState: permission.catalogState, createdAt: permission.createdAt ?? permission.createTime ?? '', updatedAt: permission.updatedAt ?? permission.updateTime ?? '' }
}

function toApiKey(key: BackendApiKey, appId: string): ApiKeyRecord {
  return { id: key.id, appId, name: key.name, keyHint: key.keyHint, scopes: key.scopes ?? [], status: toApiKeyStatus(key.status), lastUsedAt: key.lastUsedAt, createdAt: key.createdAt ?? key.createTime ?? '', updatedAt: key.updatedAt ?? key.updateTime ?? '' }
}

function toCreatedApiKey(key: BackendCreatedApiKey, appId: string): ApiKeyRecord & { secret: string } {
  const createdAt = key.createdAt ?? key.createTime ?? ''
  return { id: key.id, appId, name: '', keyHint: key.keyHint, scopes: [], status: toApiKeyStatus(key.status), createdAt, updatedAt: key.updatedAt ?? key.updateTime ?? createdAt, secret: key.apiKey }
}

function toAuditLog(log: BackendAuditLog): AuditLog {
  const actorType = toActorType(log.actorType)
  const actorName = log.actorName ?? (actorType === 'SYSTEM' ? '系统任务' : log.actorUserId ? `用户 #${log.actorUserId}` : '业务应用')
  return { id: log.id, eventId: log.eventId, traceId: log.traceId, appId: String(log.appId), eventType: Number(log.eventType), actorType, actorName, targetType: Number(log.targetType), targetId: log.targetId, result: toAuditResult(log.result), method: log.requestMethod ?? log.method ?? '', path: log.requestPath ?? log.path ?? '', requestIp: log.requestIp, errorCode: log.errorCode == null ? undefined : String(log.errorCode), errorMessage: log.errorMessage, before: log.beforeSnapshot ?? log.before, after: log.afterSnapshot ?? log.after, operationTime: log.operationTime ?? '' }
}

function toStatusCode(status: User['status']) { return status === 'ENABLED' ? 1 : 2 }
function toApiKeyStatusCode(status: ApiKeyRecord['status'] | '') { return status === 'ENABLED' ? 1 : status === 'DISABLED' ? 2 : undefined }
function toAuditResultCode(result: string) { return result === 'SUCCESS' ? 1 : result === 'FAILURE' ? 2 : result === 'DENIED' ? 3 : undefined }
function toLocalDateTime(value?: string | Date) {
  if (!value) return undefined
  const iso = value instanceof Date ? value.toISOString() : value
  return iso.replace(/Z$/, '').replace(/\.\d+$/, '')
}

export async function listApplications(params: Record<string, unknown> = {}) {
  const status = params.status === 'ENABLED' || params.status === 'DISABLED' ? toStatusCode(params.status) : params.status
  const page = (await http.get<BackendPage<BackendApplication>>('/admin/apps', { params: { appName: params.name, appCode: params.code, status, page: params.page, pageSize: params.size } })).data
  return toPageData(page, toApplication)
}
export async function getApplication(id: string) { return toApplication((await http.get<BackendApplication>(`/admin/apps/${id}`)).data) }
export async function createApplication(payload: Pick<Application, 'name' | 'code'> & Partial<Pick<Application, 'description'>>) { return toApplication((await http.post<BackendApplication>('/admin/apps', { appName: payload.name, appCode: payload.code, description: payload.description })).data) }
export async function updateApplication(id: string, payload: Partial<Pick<Application, 'name' | 'description'>>) { return toApplication((await http.put<BackendApplication>(`/admin/apps/${id}`, { appName: payload.name, description: payload.description })).data) }
export async function updateApplicationStatus(id: string, status: Application['status']) { return (await http.put<void>(`/admin/apps/${id}/status`, { status: toStatusCode(status) })).data }
export async function deleteApplication(id: string) { return (await http.delete<void>(`/admin/apps/${id}`)).data }
export async function getPermissionCatalogStatus(appId: string) { return (await http.get<PermissionSyncState>(`/admin/apps/${appId}/permission-catalog`)).data }
export async function reprocessPermissionCatalog(appId: string) { return (await http.post(`/admin/apps/${appId}/permission-catalog/reprocess`)).data }

interface UserRolesResponse { roles?: Array<{ id: string | number }>; roleIds?: string[] }
export interface UserRolesData { roleIds: string[] }
export async function listApplicationUsers(appId: string, params: Record<string, unknown> = {}) {
  const status = params.status === 'ENABLED' || params.status === 'DISABLED' ? toStatusCode(params.status) : params.status
  const page = (await http.get<BackendPage<BackendUser>>(`/admin/apps/${appId}/users`, { params: { ...params, status, pageSize: params.size } })).data
  return toPageData(page, toUser)
}
/** 用户详情：列表接口为控制响应体积不返回头像且邮箱脱敏，需要头像/完整邮箱时调用本接口。 */
export async function getUserDetail(appId: string, userId: string) { return toUser((await http.get<BackendUser>(`/admin/apps/${appId}/users/${userId}`)).data) }
export async function createApplicationUser(appId: string, payload: Omit<Partial<User>, 'appId'> & { password: string }) { return toUser((await http.post<BackendUser>(`/admin/apps/${appId}/users`, { ...payload, status: toStatusCode(payload.status ?? 'ENABLED') })).data) }
export async function updateApplicationUser(appId: string, userId: string, payload: Pick<Partial<User>, 'displayName' | 'avatarBase64' | 'email' | 'gender'>) { return toUser((await http.put<BackendUser>(`/admin/apps/${appId}/users/${userId}`, payload)).data) }
export async function updateApplicationUserStatus(appId: string, userId: string, status: User['status']) { return (await http.put<void>(`/admin/apps/${appId}/users/${userId}/status`, { status: toStatusCode(status) })).data }
export async function deleteApplicationUser(appId: string, userId: string) { return (await http.delete<void>(`/admin/apps/${appId}/users/${userId}`)).data }
export async function resetApplicationUserPassword(appId: string, userId: string, newPassword: string) { return (await http.put<void>(`/admin/apps/${appId}/users/${userId}/password`, { newPassword })).data }
export async function listApplicationUserRoles(appId: string, userId: string): Promise<UserRolesData> {
  const response = (await http.get<UserRolesResponse>(`/admin/apps/${appId}/users/${userId}/roles`)).data
  return { roleIds: response.roleIds ?? response.roles?.map((role) => String(role.id)) ?? [] }
}
export async function setApplicationUserRoles(appId: string, userId: string, roleIds: string[]) { return (await http.put<void>(`/admin/apps/${appId}/users/${userId}/roles`, { roleIds })).data }

export async function listAuditLogs(params: Record<string, unknown> = {}) {
  const date = Array.isArray(params.date) ? params.date as Array<string | Date> : []
  const page = (await http.get<BackendPage<BackendAuditLog>>('/admin/audit-logs', {
    params: {
      fromTime: toLocalDateTime(date[0]), toTime: toLocalDateTime(date[1]),
      eventId: String(params.eventId ?? '').trim() || undefined,
      traceId: String(params.traceId ?? '').trim() || undefined,
      appId: params.appId || undefined, eventType: params.eventType ?? undefined,
      actorType: params.actorType ?? undefined, targetType: params.targetType ?? undefined,
      result: toAuditResultCode(String(params.result ?? '')),
      requestIp: String(params.requestIp ?? '').trim() || undefined,
      requestMethod: params.requestMethod || undefined,
      page: params.page, pageSize: params.size,
    },
  })).data
  return toPageData(page, toAuditLog)
}
export async function getAuditLog(id: string) { return toAuditLog((await http.get<BackendAuditLog>(`/admin/audit-logs/${id}`)).data) }
export async function getAuditLoggingSettings() { return (await http.get<AuditLoggingSettings>(`/admin/audit-logs/settings`)).data }
export async function updateAuditLoggingSettings(enabled: boolean) { return (await http.put<AuditLoggingSettings>(`/admin/audit-logs/settings`, { enabled })).data }
export async function getDashboardSummary(params: { fromTime: string; toTime: string; bucket: 'HOUR' | 'DAY'; timezoneOffsetMinutes: number }) {
  return (await http.get<DashboardSummary>('/admin/dashboard/summary', { params })).data
}

export async function listApiKeys(appId: string, params: Record<string, unknown> = {}) {
  const page = (await http.get<BackendPage<BackendApiKey>>(`/admin/apps/${appId}/api-keys`, { params: { name: params.name, status: toApiKeyStatusCode((params.status ?? '') as ApiKeyRecord['status'] | ''), page: params.page, pageSize: params.size } })).data
  return toPageData(page, (item) => toApiKey(item, appId))
}
export async function getApiKey(appId: string, keyId: string) { return toApiKey((await http.get<BackendApiKey>(`/admin/apps/${appId}/api-keys/${keyId}`)).data, appId) }
export async function createApiKey(appId: string, payload: { name: string; scopes: string[] }) { return toCreatedApiKey((await http.post<BackendCreatedApiKey>(`/admin/apps/${appId}/api-keys`, payload)).data, appId) }
export async function updateApiKey(appId: string, keyId: string, payload: Pick<ApiKeyRecord, 'name' | 'scopes'>) { return toApiKey((await http.put<BackendApiKey>(`/admin/apps/${appId}/api-keys/${keyId}`, payload)).data, appId) }
export async function regenerateApiKey(appId: string, keyId: string) { return toCreatedApiKey((await http.post<BackendCreatedApiKey>(`/admin/apps/${appId}/api-keys/${keyId}/regenerate`)).data, appId) }
export async function updateApiKeyStatus(appId: string, keyId: string, status: 'ENABLED' | 'DISABLED') { return (await http.put<void>(`/admin/apps/${appId}/api-keys/${keyId}/status`, { status: status === 'ENABLED' ? 1 : 2 })).data }
export async function deleteApiKey(appId: string, keyId: string) { return (await http.delete<void>(`/admin/apps/${appId}/api-keys/${keyId}`)).data }

export async function listRoles(appId: string, params: Record<string, unknown> = {}) {
  const page = (await http.get<BackendPage<BackendRole>>(`/admin/apps/${appId}/roles`, {
    params: {
      roleName: params.roleName,
      roleCode: params.roleCode,
      description: params.description,
      page: params.page,
      pageSize: params.size,
    },
  })).data
  return toPageData(page, toRole)
}
export async function getRole(appId: string, roleId: string) { return toRole((await http.get<BackendRole>(`/admin/apps/${appId}/roles/${roleId}`)).data) }
export async function createRole(appId: string, payload: Pick<Role, 'name' | 'code' | 'description'>) { return toRole((await http.post<BackendRole>(`/admin/apps/${appId}/roles`, { roleName: payload.name, roleCode: payload.code, description: payload.description })).data) }
export async function updateRole(appId: string, roleId: string, payload: Partial<Pick<Role, 'name' | 'code' | 'description'>>) { return toRole((await http.put<BackendRole>(`/admin/apps/${appId}/roles/${roleId}`, { roleName: payload.name, roleCode: payload.code, description: payload.description })).data) }
export async function deleteRole(appId: string, roleId: string) { return (await http.delete<void>(`/admin/apps/${appId}/roles/${roleId}`)).data }
export async function getRolePermissions(appId: string, roleId: string) {
  const response = (await http.get<{ permissions: BackendPermission[] }>(`/admin/apps/${appId}/roles/${roleId}/permissions`)).data
  return { permissions: response.permissions.map(toPermission) }
}
export async function setRolePermissions(appId: string, roleId: string, permissionIds: string[]) { return (await http.put<void>(`/admin/apps/${appId}/roles/${roleId}/permissions`, { permissionIds })).data }

export async function listPermissions(appId: string, params: Record<string, unknown> = {}) {
  const page = (await http.get<BackendPage<BackendPermission>>(`/admin/apps/${appId}/permissions`, {
    params: {
      permissionName: params.permissionName,
      permissionCode: params.permissionCode,
      module: params.module,
      description: params.description,
      page: params.page,
      pageSize: params.size,
    },
  })).data
  return toPageData(page, toPermission)
}
export async function getPermission(appId: string, permissionId: string) { return toPermission((await http.get<BackendPermission>(`/admin/apps/${appId}/permissions/${permissionId}`)).data) }
export async function createPermission(appId: string, payload: Pick<Permission, 'name' | 'code' | 'module' | 'description'>) { return toPermission((await http.post<BackendPermission>(`/admin/apps/${appId}/permissions`, { permissionName: payload.name, permissionCode: payload.code, module: payload.module, description: payload.description })).data) }
export async function updatePermission(appId: string, permissionId: string, payload: Partial<Pick<Permission, 'name' | 'code' | 'module' | 'description'>>) { return toPermission((await http.put<BackendPermission>(`/admin/apps/${appId}/permissions/${permissionId}`, { permissionName: payload.name, permissionCode: payload.code, module: payload.module, description: payload.description })).data) }
export async function deletePermission(appId: string, permissionId: string) { return (await http.delete<void>(`/admin/apps/${appId}/permissions/${permissionId}`)).data }
