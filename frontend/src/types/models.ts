export type EntityStatus = 'ENABLED' | 'DISABLED'
export type UserGender = 0 | 1 | 2
export type ApiKeyStatus = 'ENABLED' | 'DISABLED'
export type PermissionSyncStatus = 'NEVER' | 'SUCCESS' | 'FAILED'
export interface PermissionSyncState { status: PermissionSyncStatus; serviceVersion?: string; catalogHash?: string; permissionCount: number; pendingRemovalCount: number; lastAttemptVersion?: string; lastAttemptAt?: string; lastSuccessAt?: string; lastError?: string }
export interface SessionUser { id: string; username: string; displayName: string; avatarBase64: string; appId: string; appName: string; gender: UserGender; lastLoginAt?: string; roles: string[] }
export interface Application { id: string; name: string; code: string; description: string; status: EntityStatus; reserved?: boolean; createdAt: string; updatedAt: string; permissionSync?: PermissionSyncState }
export interface User { id: string; appId: string; appName: string; username: string; displayName: string; avatarBase64: string; email: string; gender: UserGender; status: EntityStatus; createdAt: string; updatedAt: string; roleIds: string[] }
export interface Role { id: string; appId: string; name: string; code: string; description: string; permissionIds: string[]; createdAt: string; updatedAt: string }
export interface Permission { id: string; appId: string; name: string; code: string; module: string; description: string; catalogManaged?: boolean; catalogState?: 'ACTIVE' | 'PENDING_REMOVAL'; createdAt: string; updatedAt: string }
export interface ApiKeyRecord { id: string; appId: string; name: string; keyHint: string; scopes: string[]; status: ApiKeyStatus; lastUsedAt?: string; createdAt: string; updatedAt: string }
export interface AuditLog { id: string; eventId: string; traceId: string; appId: string; eventType: number; actorType: 'USER' | 'SYSTEM' | 'APPLICATION'; actorName: string; targetType: number; targetId: string; result: 'SUCCESS' | 'FAILURE' | 'DENIED'; method: string; path: string; requestIp?: string; errorCode?: string; errorMessage?: string; before?: unknown; after?: unknown; operationTime: string }
export interface AuditLoggingSettings { enabled: boolean }
export interface DashboardTrendMetric { bucket: string; appId: string; appName: string; count: number }
export interface DashboardApplicationMetric { appId: string; appName: string; count: number }
export interface DashboardSummary { applicationTotal: number; enabledApplicationTotal: number; disabledApplicationTotal: number; apiKeyTotal: number; disabledApiKeyTotal: number; auditTotal: number; failureAuditTotal: number; loginFailureTotal: number; trend: DashboardTrendMetric[]; ranking: DashboardApplicationMetric[] }
