import type { PermissionSyncState } from '../types/models'

export type PermissionSyncTagType = 'success' | 'warning' | 'danger'

/**
 * 权限目录同步状态的标签样式：
 * 最近一次失败为 danger；从未同步或存在待下线权限为 warning；其余为 success。
 */
export function permissionSyncTagType(sync?: PermissionSyncState): PermissionSyncTagType {
  if (sync?.status === 'FAILED') return 'danger'
  if (!sync || sync.status === 'NEVER' || sync.pendingRemovalCount > 0) return 'warning'
  return 'success'
}

/** 应用列表中使用的权限同步简短描述。 */
export function permissionSyncLabel(sync?: PermissionSyncState): string {
  if (!sync || sync.status === 'NEVER') return '从未同步'
  if (sync.status === 'FAILED') return '同步失败'
  if (sync.pendingRemovalCount > 0) return `${sync.pendingRemovalCount} 项待下线`
  return `正常 · ${sync.permissionCount} 项`
}

/** 应用概览面板中使用的权限同步状态描述。 */
export function permissionSyncStatusText(sync?: PermissionSyncState): string {
  if (sync?.status === 'FAILED') return '同步失败'
  if (!sync || sync.status === 'NEVER') return '从未同步'
  if (sync.pendingRemovalCount > 0) return '存在待下线权限'
  return '同步正常'
}
