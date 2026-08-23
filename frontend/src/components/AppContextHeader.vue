<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft } from '@element-plus/icons-vue'
import { getApplication, updateApplication } from '../api/admin'
import type { Application } from '../types/models'
import StatusTag from './StatusTag.vue'
import ApplicationEditDialog from './apps/ApplicationEditDialog.vue'
import { notify } from '../utils/notify'
import { createLatestRequestGuard } from '../utils/latest-request'

const route = useRoute()
const router = useRouter()
const appId = computed(() => String(route.params.appId))
const app = ref<Application>()
const editVisible = ref(false)
const saving = ref(false)
const loadGuard = createLatestRequestGuard()
const emit = defineEmits<{
  applicationUpdated: [application: Application]
}>()
const tabs = [
  ['overview', '概览'],
  ['users', '用户'],
  ['roles', '角色'],
  ['permissions', '权限'],
  ['api-keys', 'API Key'],
]

watch(appId, async (requestedAppId) => {
  const ticket = loadGuard.begin()
  app.value = undefined
  editVisible.value = false
  try {
    const application = await getApplication(requestedAppId)
    if (loadGuard.isCurrent(ticket)) app.value = application
  } catch (reason) {
    if (loadGuard.isCurrent(ticket)) {
      app.value = undefined
      notify.apiError(reason, '加载应用信息失败')
    }
  }
}, { immediate: true })

async function saveApplication(payload: { name: string; description: string }) {
  if (!app.value) return
  const requestedAppId = app.value.id
  saving.value = true
  try {
    const updated = await updateApplication(requestedAppId, payload)
    if (appId.value !== requestedAppId) return
    app.value = updated
    editVisible.value = false
    emit('applicationUpdated', updated)
    notify.success('应用信息已更新')
  } catch (reason) {
    notify.apiError(reason, '更新应用失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="context">
    <div class="title-row">
      <el-button text circle aria-label="返回应用列表" @click="router.push('/apps')">
        <el-icon><ArrowLeft /></el-icon>
      </el-button>
      <div class="identity">
        <div>
          <h1>{{ app?.name || '应用详情' }}</h1>
          <StatusTag v-if="app" :status="app.status" />
        </div>
        <p v-if="app">
          <span class="mono">{{ app.code }}</span>
          <span>创建于 {{ app.createdAt }}</span>
        </p>
      </div>
      <span class="spacer" />
      <el-button :disabled="!app" @click="editVisible = true">编辑应用</el-button>
    </div>
    <nav>
      <router-link v-for="tab in tabs" :key="tab[0]" :to="`/apps/${appId}/${tab[0]}`">
        {{ tab[1] }}
      </router-link>
    </nav>
    <ApplicationEditDialog
      v-model="editVisible"
      :application="app"
      :loading="saving"
      @save="saveApplication"
    />
  </div>
</template>

<style scoped>
.context { position: sticky; top: 0; z-index: 8; background: #fff; border-bottom: 1px solid var(--border); }
.title-row { min-height: 92px; padding: 16px 24px; display: flex; align-items: center; gap: 12px; }
.identity > div { display: flex; align-items: center; gap: 10px; }
.identity h1 { margin: 0; font-size: 22px; }
.identity p { margin: 8px 0 0; display: flex; gap: 18px; color: var(--text-secondary); font-size: 12px; }
.spacer { flex: 1; }
nav { height: 48px; padding: 0 64px; display: flex; gap: 28px; border-top: 1px solid #f0f1f3; }
nav a { height: 48px; display: flex; align-items: center; color: var(--text-regular); position: relative; }
nav a.router-link-active { color: var(--primary); font-weight: 600; }
nav a.router-link-active::after { content: ''; position: absolute; inset: auto 0 0; height: 2px; background: var(--primary); }
@media (max-width: 767px) {
  .title-row { padding: 14px 12px; align-items: flex-start; }
  .identity p { flex-direction: column; gap: 2px; }
  .title-row > .el-button:not(:first-child) { display: none; }
  nav { padding: 0 16px; gap: 22px; overflow-x: auto; white-space: nowrap; }
  .context { position: static; }
}
</style>
