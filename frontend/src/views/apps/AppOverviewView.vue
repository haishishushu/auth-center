<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { notify } from '../../utils/notify'
import { Key, Lock, User, UserFilled } from '@element-plus/icons-vue'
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

const route = useRoute()
const router = useRouter()
const appId = computed(() => String(route.params.appId))
const app = ref<Application>()
const loading = ref(false)
const reprocessing = ref(false)
const loadGuard = createLatestRequestGuard()
const counts = ref({ users: 0, roles: 0, permissions: 0, 'api-keys': 0 })

const resources = computed(() => [
  { label: '用户', value: counts.value.users, path: 'users', icon: User },
  { label: '角色', value: counts.value.roles, path: 'roles', icon: UserFilled },
  { label: '权限', value: counts.value.permissions, path: 'permissions', icon: Lock },
  { label: 'API Key', value: counts.value['api-keys'], path: 'api-keys', icon: Key },
])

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
    if (!loadGuard.isCurrent(ticket)) return
    app.value = application
    counts.value = {
      users: users.total,
      roles: roles.total,
      permissions: permissions.total,
      'api-keys': apiKeys.total,
    }
  } catch (reason) {
    if (loadGuard.isCurrent(ticket)) notify.apiError(reason, '加载应用概览失败')
  } finally {
    if (loadGuard.isCurrent(ticket)) loading.value = false
  }
}

async function reprocess() {
  if (reprocessing.value) return
  reprocessing.value = true
  try {
    await reprocessPermissionCatalog(appId.value)
    notify.success('最近一次成功的权限目录已重新处理')
    await load()
  } catch (reason) {
    notify.apiError(reason, '重新处理权限目录失败')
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
  <div>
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
  </div>
</template>

<style scoped>
.content { padding: 24px; display: grid; gap: 20px; min-height: 300px; }
.info, .resources { padding: 22px; }
.info h2, .resources h2, .integration h2 { margin: 0 0 20px; font-size: 16px; }
.resources > div { display: grid; grid-template-columns: repeat(4, 1fr); border: 1px solid var(--border); }
.resources button { min-height: 96px; padding: 20px; display: grid; grid-template-columns: 28px 1fr auto; align-items: center; border: 0; border-right: 1px solid var(--border); background: #fff; text-align: left; cursor: pointer; }
.resources button:last-child { border: 0; }
.resources button:hover { background: var(--primary-light); }
.resources .el-icon { font-size: 20px; color: var(--primary); }
.resources strong { font-size: 24px; }
.integration { padding: 6px 10px; display: grid; grid-template-columns: 3px 1fr; gap: 16px; }
.integration .line { background: var(--primary); }
.integration h2 { margin-bottom: 5px; }
.integration p { margin: 0; color: var(--text-regular); line-height: 1.7; }
@media (max-width: 700px) {
  .content { padding: 14px; }
  .resources > div { grid-template-columns: 1fr; }
  .resources button { min-height: 68px; border-right: 0; border-bottom: 1px solid var(--border); }
  .info :deep(.el-descriptions__body .el-descriptions__table) { display: block; }
  .info :deep(.el-descriptions__cell) { display: block; }
}
</style>
