<script setup lang="ts">
import { computed } from 'vue'
import { RefreshRight, WarningFilled } from '@element-plus/icons-vue'
import type { PermissionSyncState } from '../../types/models'
import { permissionSyncStatusText, permissionSyncTagType } from '../../utils/permission-sync'

const props = defineProps<{ sync?: PermissionSyncState; loading?: boolean }>()
defineEmits<{ reprocess: [] }>()

const status = computed(() => props.sync?.status ?? 'NEVER')
const hasSnapshot = computed(() => Boolean(props.sync?.lastSuccessAt))
// 状态标签样式与文案统一复用 utils/permission-sync，与应用列表保持一致口径
const tagType = computed(() => permissionSyncTagType(props.sync))
const statusText = computed(() => permissionSyncStatusText(props.sync))
</script>

<template>
  <section class="page-section sync-panel" :class="`is-${status.toLowerCase()}`">
    <div class="panel-heading">
      <div>
        <div class="title-line">
          <h2>权限目录同步</h2>
          <el-tag :type="tagType" effect="light">{{ statusText }}</el-tag>
        </div>
        <p>目录由第三方服务或 CI/CD 主动上传，中台不会轮询第三方服务。</p>
      </div>
      <el-button
        type="success"
        :icon="RefreshRight"
        :loading="loading"
        :disabled="!hasSnapshot"
        @click="$emit('reprocess')"
      >重新处理最近快照</el-button>
    </div>

    <el-alert
      v-if="status === 'FAILED'"
      type="error"
      :closable="false"
      show-icon
      title="最近一次同步失败，当前仍保留最近成功的权限目录"
      :description="sync?.lastError"
    />
    <el-alert
      v-else-if="status === 'NEVER'"
      type="warning"
      :closable="false"
      show-icon
      title="该应用尚未上传权限目录"
      description="首次部署应在 CI/CD 中完成上传后再通过就绪检查。"
    />
    <el-alert
      v-else-if="(sync?.pendingRemovalCount ?? 0) > 0"
      type="warning"
      :closable="false"
      show-icon
      :icon="WarningFilled"
      :title="`${sync?.pendingRemovalCount} 个权限已标记为待下线`"
      description="待下线权限不会参与新的鉴权判断，请确认角色引用后再由管理员清理。"
    />

    <el-descriptions :column="3" border class="details">
      <el-descriptions-item label="服务版本">{{ sync?.serviceVersion || '—' }}</el-descriptions-item>
      <el-descriptions-item label="目录权限数">{{ sync?.permissionCount ?? 0 }}</el-descriptions-item>
      <el-descriptions-item label="待下线">{{ sync?.pendingRemovalCount ?? 0 }}</el-descriptions-item>
      <el-descriptions-item label="最近尝试">{{ sync?.lastAttemptAt || '—' }}</el-descriptions-item>
      <el-descriptions-item label="最近成功">{{ sync?.lastSuccessAt || '—' }}</el-descriptions-item>
      <el-descriptions-item label="目录哈希">
        <span class="mono hash" :title="sync?.catalogHash">{{ sync?.catalogHash?.slice(0, 12) || '—' }}</span>
      </el-descriptions-item>
    </el-descriptions>
  </section>
</template>

<style scoped>
.sync-panel { padding: 20px; border-left: 3px solid var(--success); }
.sync-panel.is-failed { border-left-color: var(--danger); }
.sync-panel.is-never { border-left-color: var(--warning); }
.panel-heading { display: flex; justify-content: space-between; gap: 20px; align-items: flex-start; }
.title-line { display: flex; align-items: center; gap: 10px; }
h2 { margin: 0; font-size: 16px; }
.panel-heading p { margin: 7px 0 0; color: var(--text-secondary); font-size: 13px; }
.details { margin-top: 14px; }
.hash { cursor: help; }
@media (max-width: 700px) {
  .panel-heading { flex-direction: column; }
  .panel-heading .el-button { width: 100%; }
  .details :deep(.el-descriptions__body .el-descriptions__table) { display: block; }
  .details :deep(.el-descriptions__cell) { display: block; }
}
</style>
