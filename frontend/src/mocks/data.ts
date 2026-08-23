import type { ApiKeyRecord, Application, AuditLog, Permission, Role, User } from '../types/models'

export const applications: Application[] = [
  { id: 'app-admin', name: '权限管理中台', code: 'AUTH_CENTER', description: '系统保留管理应用', status: 'ENABLED', reserved: true, createdAt: '2026-01-08 09:30:00', updatedAt: '2026-08-20 09:30:00', permissionSync: { status: 'SUCCESS', serviceVersion: '1.0.0', catalogHash: '809f4e2457ec7b83f8d17b624306a35f7d76d5aa42dd1dc6a8bd39a1479d0a11', permissionCount: 12, pendingRemovalCount: 0, lastAttemptVersion: '1.0.0', lastAttemptAt: '2026-08-20 09:30:00', lastSuccessAt: '2026-08-20 09:30:00' } },
  { id: 'app-order', name: '订单服务', code: 'ORDER_SERVICE', description: '交易与履约业务', status: 'ENABLED', createdAt: '2026-03-12 11:20:00', updatedAt: '2026-08-20 09:42:00', permissionSync: { status: 'FAILED', serviceVersion: '2.4.1', catalogHash: '6a7cf12bf28fb622d6ceaa8402a15817cd5cc7121b890f8fa34d342b4712d901', permissionCount: 18, pendingRemovalCount: 2, lastAttemptVersion: '2.5.0', lastAttemptAt: '2026-08-20 09:42:00', lastSuccessAt: '2026-08-18 16:10:00', lastError: '同步失败，业务码=40902' } },
  { id: 'app-data', name: '数据门户', code: 'DATA_PORTAL', description: '指标查询与报表门户', status: 'DISABLED', createdAt: '2026-04-20 14:15:00', updatedAt: '2026-04-20 14:15:00' },
]
const usernames = ['admin', 'audit.viewer', 'security.ops', 'platform.owner', 'order.admin', 'order.viewer', 'fulfillment.ops', 'finance.reader', 'support.agent', 'data.admin', 'analyst.li', 'report.bot']
const displayNames = ['系统管理员', '审计专员', '安全运营', '平台负责人', '订单管理员', '订单观察员', '履约运营', '财务只读', '客服专员', '数据管理员', '分析师李明', '报表机器人']
export const users: User[] = usernames.map((username, index) => ({
  id: `user-${index + 1}`, appId: index < 4 ? 'app-admin' : index < 9 ? 'app-order' : 'app-data', username, displayName: displayNames[index]!,
  appName: index < 4 ? '权限管理中台' : index < 9 ? '订单服务' : '数据门户', avatarBase64: '',
  email: `user${index + 1}@example.com`, gender: (index % 3) as 0 | 1 | 2, status: index === 10 ? 'DISABLED' : 'ENABLED',
  createdAt: `2026-0${(index % 6) + 1}-${String((index % 25) + 1).padStart(2, '0')} 10:24:00`, updatedAt: `2026-08-${String((index % 20) + 1).padStart(2, '0')} 10:24:00`, roleIds: index % 2 ? ['role-viewer'] : ['role-admin'],
}))
export const roles: Role[] = [
  { id: 'role-admin', appId: 'app-order', name: '应用管理员', code: 'APP_ADMIN', description: '管理应用内全部资源', permissionIds: ['p1', 'p2', 'p3'], createdAt: '2026-03-12 12:00:00', updatedAt: '2026-08-20 10:00:00' },
  { id: 'role-viewer', appId: 'app-order', name: '只读观察员', code: 'VIEWER', description: '查看订单与审计记录', permissionIds: ['p1'], createdAt: '2026-03-13 09:00:00', updatedAt: '2026-08-20 10:00:00' },
  { id: 'role-ops', appId: 'app-order', name: '履约运营', code: 'FULFILLMENT_OPS', description: '处理履约流程', permissionIds: ['p1', 'p3'], createdAt: '2026-03-14 09:00:00', updatedAt: '2026-08-20 10:00:00' },
]
export const permissions: Permission[] = [
  ['p1', '查看订单', 'order:read', '订单'], ['p2', '删除订单', 'order:delete', '订单'], ['p3', '处理履约', 'fulfillment:update', '履约'], ['p5', '退款审核', 'refund:approve', '售后'], ['p7', '查看客户', 'customer:read', '客户'],
].map(([id, name, code, module]) => ({ id: id!, appId: 'app-order', name: name!, code: code!, module: module!, description: `${name}相关操作`, createdAt: '2026-03-12 12:10:00', updatedAt: '2026-08-21 15:30:00' }))
export const apiKeys: ApiKeyRecord[] = [
  { id: 'key-1', appId: 'app-order', name: '生产网关', keyHint: 'sk-live-****8K2P', scopes: ['AUTH', 'INTROSPECT'], status: 'ENABLED', lastUsedAt: '2026-08-17 09:42:18', createdAt: '2026-06-01 08:00:00', updatedAt: '2026-08-17 09:42:18' },
  { id: 'key-2', appId: 'app-order', name: '权限校验服务', keyHint: 'sk-live-****4D7M', scopes: ['PERMISSION_CHECK'], status: 'ENABLED', lastUsedAt: '2026-08-17 09:40:03', createdAt: '2026-06-05 10:30:00', updatedAt: '2026-08-17 09:40:03' },
  { id: 'key-3', appId: 'app-order', name: '预发布环境', keyHint: 'sk-test-****1C9Q', scopes: ['AUTH'], status: 'DISABLED', createdAt: '2026-07-10 16:00:00', updatedAt: '2026-07-10 16:00:00' },
]
export const auditLogs: AuditLog[] = Array.from({ length: 12 }, (_, index) => ({
  id: `audit-${index + 1}`, eventId: `evt-20260817-${1000 + index}`, traceId: `tr-${(92831 + index).toString(16)}`, appId: index % 3 === 0 ? 'app-admin' : 'app-order',
  eventType: [1, 2, 6, 5][index % 4]!, actorType: index % 5 === 0 ? 'SYSTEM' : 'USER', actorName: index % 5 === 0 ? '系统任务' : '系统管理员',
  targetType: [2, 3, 7, 5][index % 4]!, targetId: `target-${index + 1}`, result: index === 7 ? 'FAILURE' : 'SUCCESS', method: index % 2 ? 'PUT' : 'POST', path: `/api/admin/resource/${index + 1}`, requestIp: '127.0.0.1',
  errorCode: index === 7 ? '40901' : undefined, before: index % 3 ? { status: 'DISABLED' } : undefined, after: { status: 'ENABLED', version: index + 1 }, operationTime: `2026-08-17 09:${String(58 - index * 3).padStart(2, '0')}:20`,
}))
