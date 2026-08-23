<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { CircleCheckFilled, CircleCloseFilled, Key, Loading, Lock, User, UserFilled, WarningFilled } from '@element-plus/icons-vue'
import {
  getApplication,
  listApiKeys,
  listApplicationUsers,
  listPermissions,
  listRoles,
  reprocessPermissionCatalog,
} from '../../api/admin'
import type { Application } from '../../types/models'
import AppContextHeader from '../../components/AppContextHeader.vue'
import StatusTag from '../../components/StatusTag.vue'
import PermissionSyncStatusPanel from '../../components/apps/PermissionSyncStatusPanel.vue'
import { createLatestRequestGuard } from '../../utils/latest-request'
import { notify } from '../../utils/notify'

type ReprocessPhase = 'processing' | 'refreshing' | 'success' | 'failed'
type ReprocessDialogMode = 'confirm' | 'progress'

const route = useRoute()
const router = useRouter()
const appId = computed(() => String(route.params.appId))
const app = ref<Application>()
const loading = ref(false)
const reprocessing = ref(false)
const reprocessDialogOpen = ref(false)
const reprocessDialogMode = ref<ReprocessDialogMode>('confirm')
const progressPhase = ref<ReprocessPhase>('processing')
const progressPercent = ref(18)
const progressError = ref('')
const loadGuard = createLatestRequestGuard()
const counts = ref({ users: 0, roles: 0, permissions: 0, 'api-keys': 0 })

const resources = computed(() => [
  { label: '用户', value: counts.value.users, path: 'users', icon: User },
  { label: '角色', value: counts.value.roles, path: 'roles', icon: UserFilled },
  { label: '权限', value: counts.value.permissions, path: 'permissions', icon: Lock },
  { label: 'API Key', value: counts.value['api-keys'], path: 'api-keys', icon: Key },
])

const progressRunning = computed(() => progressPhase.value === 'processing' || progressPhase.value === 'refreshing')
const reprocessDialogTitle = computed(() => reprocessDialogMode.value === 'confirm'
  ? '确认重新处理最近快照'
  : '权限目录同步进度')
const progressStatus = computed(() => {
  if (progressPhase.value === 'success') return 'success'
  if (progressPhase.value === 'failed') return 'exception'
  return undefined
})
const progressStep = computed(() => {
  if (progressPhase.value === 'failed') return progressPercent.value >= 72 ? 1 : 0
  if (progressPhase.value === 'processing') return 0
  if (progressPhase.value === 'refreshing') return 1
  return 3
})
const progressTitle = computed(() => ({
  processing: '正在重新处理权限目录',
  refreshing: '正在刷新同步状态',
  success: '权限目录已重新处理',
  failed: '重新处理未完成',
})[progressPhase.value])
const progressDescription = computed(() => {
  if (progressPhase.value === 'processing') return '正在使用最近一次成功快照重放权限目录，不会调用第三方服务。'
  if (progressPhase.value === 'refreshing') return '快照处理已完成，正在刷新同步状态与资源摘要。'
  if (progressPhase.value === 'success') return '同步状态、权限数量和资源摘要均已更新。'
  return progressError.value || '处理过程中发生异常，请稍后重试。'
})

function applyApplication(application: Application) {
  app.value = application
}

async function load() {
  const requestedAppId = appId.value
  const ticket = loadGuard.begin()
  loading.value = true
  try {
    const [application, users, roles, permissions, apiKeys] = await Promise.all([
      getApplication(requestedAppId),
      listApplicationUsers(requestedAppId, { page: 1, size: 1 }),
      listRoles(requestedAppId, { page: 1, size: 1 }),
      listPermissions(requestedAppId, { page: 1, size: 1 }),
      listApiKeys(requestedAppId, { page: 1, size: 1 }),
    ])
    if (!loadGuard.isCurrent(ticket)) return false
    app.value = application
    counts.value = {
      users: users.total,
      roles: roles.total,
      permissions: permissions.total,
      'api-keys': apiKeys.total,
    }
    return true
  } catch (reason) {
    if (loadGuard.isCurrent(ticket)) notify.apiError(reason, '加载应用概览失败')
    return false
  } finally {
    if (loadGuard.isCurrent(ticket)) loading.value = false
  }
}

function handleReprocessDialogClose(done: () => void) {
  if (!progressRunning.value) done()
}

function reprocess() {
  if (reprocessing.value) return
  reprocessDialogMode.value = 'confirm'
  reprocessDialogOpen.value = true
}

async function confirmReprocess() {
  if (reprocessing.value) return

  // 确认态和进度态共用同一个弹窗，避免关闭确认框后再次打开进度框造成页面抖动。
  reprocessing.value = true
  progressPhase.value = 'processing'
  progressPercent.value = 18
  progressError.value = ''
  reprocessDialogMode.value = 'progress'
  await nextTick()

  try {
    await reprocessPermissionCatalog(appId.value)
    progressPhase.value = 'refreshing'
    progressPercent.value = 72

    const refreshed = await load()
    if (!refreshed) throw new Error('快照已处理，但页面状态刷新失败，请关闭弹窗后手动刷新页面。')

    progressPhase.value = 'success'
    progressPercent.value = 100
  } catch (reason) {
    progressPhase.value = 'failed'
    progressError.value = reason instanceof Error && reason.message
      ? reason.message
      : '重新处理权限目录失败，请稍后重试。'
  } finally {
    reprocessing.value = false
  }
}

watch(appId, () => {
  app.value = undefined
  counts.value = { users: 0, roles: 0, permissions: 0, 'api-keys': 0 }
  void load()
}, { immediate: true })
</script>

<template>
  <div class="overview-page">
    <AppContextHeader @application-updated="applyApplication" />
    <div v-loading="loading" class="content">
      <section v-if="app" class="page-section info">
        <h2>基本信息</h2>
        <el-descriptions :column="2">
          <el-descriptions-item label="应用名称">{{ app.name }}</el-descriptions-item>
          <el-descriptions-item label="应用编码"><span class="mono">{{ app.code }}</span></el-descriptions-item>
          <el-descriptions-item label="状态"><StatusTag :status="app.status" /></el-descriptions-item>
          <el-descriptions-item label="应用描述" :span="2">{{ app.description || '—' }}</el-descriptions-item>
        </el-descriptions>
      </section>

      <PermissionSyncStatusPanel
        v-if="app"
        :sync="app.permissionSync"
        :loading="reprocessing"
        @reprocess="reprocess"
      />

      <section class="page-section resources">
        <h2>资源摘要</h2>
        <div>
          <button
            v-for="item in resources"
            :key="item.path"
            @click="router.push(`/apps/${appId}/${item.path}`)"
          >
            <el-icon><component :is="item.icon" /></el-icon>
            <span>{{ item.label }}</span>
            <strong>{{ item.value }}</strong>
          </button>
        </div>
      </section>

      <section class="integration">
        <div class="line" />
        <div>
          <h2>接入方式</h2>
          <p>运行时 API Key 用于认证与鉴权；权限目录建议由 CI/CD 使用仅含 PERMISSION_SYNC 范围的专用 Key 主动上传。</p>
        </div>
      </section>
    </div>

    <el-dialog
      v-model="reprocessDialogOpen"
      :class="['sync-progress-dialog', { 'is-confirming': reprocessDialogMode === 'confirm' }]"
      :title="reprocessDialogTitle"
      width="min(500px, 94vw)"
      style="--el-dialog-margin-top: clamp(24px, calc(50dvh - 92px), 34vh)"
      :close-on-click-modal="!progressRunning"
      :close-on-press-escape="!progressRunning"
      :show-close="!progressRunning"
      :lock-scroll="false"
      :before-close="handleReprocessDialogClose"
    >
      <template v-if="reprocessDialogMode === 'confirm'">
        <div class="reprocess-confirmation">
          <el-icon><WarningFilled /></el-icon>
          <p>将使用中台保存的最近一次成功快照重新处理权限目录。该操作不会调用第三方服务，处理期间请勿重复提交。</p>
        </div>
      </template>

      <template v-else>
        <div class="progress-summary" :class="['is-', progressPhase].join('')">
          <el-icon class="progress-icon">
            <Loading v-if="progressRunning" />
            <CircleCheckFilled v-else-if="progressPhase === 'success'" />
            <CircleCloseFilled v-else />
          </el-icon>
          <div>
            <h3>{{ progressTitle }}</h3>
            <p>{{ progressDescription }}</p>
          </div>
        </div>

        <div class="progress-heading">
          <span>总体进度</span>
          <strong>{{ progressPercent }}%</strong>
        </div>
        <el-progress
          :percentage="progressPercent"
          :status="progressStatus"
          :stroke-width="10"
          :show-text="false"
          :striped="progressRunning"
          :striped-flow="progressRunning"
        />

        <el-steps
          class="progress-steps"
          :active="progressStep"
          finish-status="success"
          :process-status="progressPhase === 'failed' ? 'error' : 'process'"
          align-center
        >
          <el-step title="读取快照" description="重放最近成功目录" />
          <el-step title="刷新状态" description="更新权限与摘要" />
          <el-step title="处理完成" description="展示最新结果" />
        </el-steps>
      </template>

      <template #footer>
        <template v-if="reprocessDialogMode === 'confirm'">
          <el-button @click="reprocessDialogOpen = false">取消</el-button>
          <el-button type="success" @click="confirmReprocess">确认重新处理</el-button>
        </template>
        <template v-else>
          <span v-if="progressRunning" class="progress-tip">同步处理中，请勿关闭页面或重复提交</span>
          <el-button
            v-else
            :type="progressPhase === 'success' ? 'success' : 'primary'"
            @click="reprocessDialogOpen = false"
          >{{ progressPhase === 'success' ? '完成' : '关闭' }}</el-button>
        </template>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.content { padding: 18px 24px 14px; display: grid; gap: 16px; min-height: 300px; }
.info, .resources { padding: 20px; }
.info h2, .resources h2, .integration h2 { margin: 0 0 16px; font-size: 16px; }
.resources > div { display: grid; grid-template-columns: repeat(4, 1fr); border: 1px solid var(--border); }
.resources button { min-height: 84px; padding: 20px; display: grid; grid-template-columns: 28px 1fr auto; align-items: center; border: 0; border-right: 1px solid var(--border); background: #fff; text-align: left; cursor: pointer; }
.resources button:last-child { border: 0; }
.resources button:hover { background: var(--primary-light); }
.resources .el-icon { font-size: 20px; color: var(--primary); }
.resources strong { font-size: 24px; }
.integration { padding: 2px 10px; display: grid; grid-template-columns: 3px 1fr; gap: 16px; }
.integration .line { background: var(--primary); }
.integration h2 { margin-bottom: 5px; }
.integration p { margin: 0; color: var(--text-regular); line-height: 1.7; }
.sync-progress-dialog :deep(.el-dialog__body) { min-height: 278px; }
.sync-progress-dialog.is-confirming :deep(.el-dialog__body) { min-height: 0; }
.reprocess-confirmation { display: grid; grid-template-columns: 28px 1fr; gap: 12px; align-items: start; padding: 4px; }
.reprocess-confirmation .el-icon { margin-top: 2px; color: var(--warning); font-size: 24px; }
.reprocess-confirmation p { margin: 0; color: var(--text-secondary); font-size: 14px; line-height: 1.7; }
.progress-summary { display: grid; grid-template-columns: 44px 1fr; gap: 14px; align-items: start; padding: 16px; border: 1px solid #dbeafe; border-radius: 8px; background: #f7fbff; }
.progress-summary.is-success { border-color: #bbf7d0; background: #f0fdf4; }
.progress-summary.is-failed { border-color: #fecaca; background: #fef2f2; }
.progress-icon { width: 44px; height: 44px; border-radius: 50%; background: #e8f2ff; color: var(--primary); font-size: 24px; }
.progress-summary.is-success .progress-icon { background: #dcfce7; color: var(--success); }
.progress-summary.is-failed .progress-icon { background: #fee2e2; color: var(--danger); }
.progress-summary.is-processing .progress-icon, .progress-summary.is-refreshing .progress-icon { animation: spin 1.1s linear infinite; }
.progress-summary h3 { margin: 1px 0 6px; font-size: 16px; }
.progress-summary p { margin: 0; color: var(--text-secondary); font-size: 13px; line-height: 1.65; }
.progress-heading { display: flex; justify-content: space-between; align-items: center; margin: 22px 0 8px; color: var(--text-secondary); font-size: 13px; }
.progress-heading strong { color: var(--text-primary); font-size: 15px; font-variant-numeric: tabular-nums; }
.progress-steps { margin-top: 28px; }
.progress-steps :deep(.el-step__title) { font-size: 13px; }
.progress-steps :deep(.el-step__description) { padding: 0 6px; font-size: 12px; line-height: 1.5; }
.progress-tip { margin-right: 12px; color: var(--text-secondary); font-size: 12px; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (min-width: 992px) and (min-height: 900px) {
  .overview-page { height: calc(100dvh - var(--topbar-height)); overflow: hidden; }
  .content { height: calc(100dvh - var(--topbar-height) - 140px); min-height: 0; overflow: hidden; }
}
@media (max-width: 700px) {
  .content { padding: 14px; }
  .resources > div { grid-template-columns: 1fr; }
  .resources button { min-height: 68px; border-right: 0; border-bottom: 1px solid var(--border); }
  .info :deep(.el-descriptions__body .el-descriptions__table) { display: block; }
  .info :deep(.el-descriptions__cell) { display: block; }
  .progress-steps :deep(.el-step__description) { display: none; }
}
</style>
