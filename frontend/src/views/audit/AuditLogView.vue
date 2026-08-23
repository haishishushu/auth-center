<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { CopyDocument, RefreshLeft, Search, SwitchButton } from '@element-plus/icons-vue'
import { notify } from '../../utils/notify'
import { copyText } from '../../utils/clipboard'
import { getAuditLoggingSettings, listApplications, listAuditLogs, updateAuditLoggingSettings } from '../../api/admin'
import type { Application, AuditLog } from '../../types/models'
import StatusTag from '../../components/StatusTag.vue'

const eventTypeOptions = [
  { value: 1, label: '创建' }, { value: 2, label: '更新' }, { value: 3, label: '删除' },
  { value: 4, label: '状态变更' }, { value: 5, label: '凭证重置' }, { value: 6, label: '登录成功' },
  { value: 7, label: '登录失败' }, { value: 8, label: '访问拒绝' }, { value: 9, label: '权限目录同步' },
  { value: 10, label: '系统异常' },
]
const actorTypeOptions = [
  { value: 1, label: '用户' }, { value: 2, label: '系统' }, { value: 3, label: '业务应用' },
]
const targetTypeOptions = [
  { value: 1, label: '应用' }, { value: 2, label: '用户' }, { value: 3, label: '角色' },
  { value: 4, label: '权限' }, { value: 5, label: 'API Key' }, { value: 6, label: '权限目录' },
  { value: 7, label: '会话' },
]
const requestMethodOptions = ['GET', 'POST', 'PUT', 'DELETE']
const apps = ref<Application[]>([])
const rows = ref<AuditLog[]>([])
const total = ref(0)
const detail = ref<AuditLog | null>(null)
const auditLoggingEnabled = ref(true)
const auditLoggingPending = ref(false)
const query = reactive({
  date: [] as string[], eventId: '', traceId: '', appId: '', eventType: undefined as number | undefined,
  actorType: undefined as number | undefined, targetType: undefined as number | undefined, result: '',
  requestIp: '', requestMethod: '', page: 1, size: 10,
})

function appName(appId: string) {
  return apps.value.find((item) => item.id === appId)?.name || '—'
}
function optionLabel(options: Array<{ value: number; label: string }>, value: number) {
  return options.find((item) => item.value === value)?.label ?? '—'
}
function eventTypeLabel(value: number) { return optionLabel(eventTypeOptions, value) }
function targetTypeLabel(value: number) { return optionLabel(targetTypeOptions, value) }
function actorTypeLabel(value: AuditLog['actorType']) {
  return value === 'USER' ? '用户' : value === 'SYSTEM' ? '系统' : '业务应用'
}
function sanitizeIpv4Input(value: string) {
  query.requestIp = value.replace(/[^\d.]/g, '').slice(0, 15)
}
function isIpv4(value: string) {
  const parts = value.split('.')
  return parts.length === 4 && parts.every((part) => /^\d{1,3}$/.test(part) && Number(part) <= 255)
}
function snapshotJson(snapshot: unknown) {
  if (snapshot == null || snapshot === '') return '无快照'
  try {
    return JSON.stringify(typeof snapshot === 'string' ? JSON.parse(snapshot) : snapshot, null, 2)
  } catch {
    return String(snapshot)
  }
}
async function load() {
  try {
    const [appPage, auditPage, settings] = await Promise.all([listApplications(), listAuditLogs(query), getAuditLoggingSettings()])
    apps.value = appPage.records
    rows.value = auditPage.records
    total.value = auditPage.total
    auditLoggingEnabled.value = settings.enabled
  } catch (reason) {
    notify.apiError(reason, '加载审计日志失败')
  }
}
function search() {
  if (query.requestIp && !isIpv4(query.requestIp)) {
    notify.warning('请求 IP 地址仅支持 IPv4 格式，例如 192.168.0.1')
    return
  }
  query.page = 1
  void load()
}
async function toggleAuditLogging() {
  if (auditLoggingPending.value) return false

  const nextEnabled = !auditLoggingEnabled.value
  auditLoggingPending.value = true
  try {
    const settings = await updateAuditLoggingSettings(nextEnabled)
    auditLoggingEnabled.value = settings.enabled
    if (settings.enabled !== nextEnabled) {
      notify.error('审计日志状态更新未生效，请刷新页面后重试')
      return false
    }
    if (settings.enabled) {
      notify.success('审计日志已开启，新操作将继续记录')
    } else {
      notify.error('审计日志已关闭，后续新操作将不再记录')
    }
    return true
  } catch (reason) {
    notify.apiError(reason, '更新审计日志开关失败')
    return false
  } finally {
    auditLoggingPending.value = false
  }
}
function resetFilters() {
  Object.assign(query, {
    date: [], eventId: '', traceId: '', appId: '', eventType: undefined, actorType: undefined,
    targetType: undefined, result: '', requestIp: '', requestMethod: '', page: 1,
  })
  void load()
}
onMounted(load)
</script>

<template>
  <div class="content">
    <section class="filters page-section">
      <div class="main-filter">
        <el-input v-model="query.eventId" clearable placeholder="事件 ID" />
        <el-input v-model="query.traceId" clearable placeholder="链路 ID" />
        <el-select v-model="query.appId" clearable placeholder="所属应用"><el-option v-for="app in apps" :key="app.id" :label="app.name" :value="app.id" /></el-select>
        <el-select v-model="query.eventType" clearable placeholder="事件类型"><el-option v-for="item in eventTypeOptions" :key="item.value" :label="item.label" :value="item.value" /></el-select>
        <el-select v-model="query.actorType" clearable placeholder="操作类型"><el-option v-for="item in actorTypeOptions" :key="item.value" :label="item.label" :value="item.value" /></el-select>
        <el-select v-model="query.targetType" clearable placeholder="目标类型"><el-option v-for="item in targetTypeOptions" :key="item.value" :label="item.label" :value="item.value" /></el-select>
        <el-select v-model="query.result" clearable placeholder="请求结果"><el-option label="成功" value="SUCCESS" /><el-option label="失败" value="FAILURE" /><el-option label="拒绝" value="DENIED" /></el-select>
        <el-input v-model="query.requestIp" clearable maxlength="15" placeholder="请求IP地址" @input="sanitizeIpv4Input" />
        <el-select v-model="query.requestMethod" clearable placeholder="请求方法"><el-option v-for="method in requestMethodOptions" :key="method" :label="method" :value="method" /></el-select>
        <el-date-picker v-model="query.date" class="audit-date-range" type="datetimerange" format="YYYY-MM-DD" start-placeholder="开始时间" end-placeholder="结束时间" />
        <div class="filter-actions">
          <el-button :icon="RefreshLeft" @click="resetFilters">重置</el-button>
          <el-button type="primary" :icon="Search" @click="search">查询</el-button>
          <el-button
            class="audit-log-toggle"
            :type="auditLoggingEnabled ? 'danger' : 'primary'"
            :icon="SwitchButton"
            :loading="auditLoggingPending"
            role="switch"
            :aria-checked="auditLoggingEnabled"
            :aria-label="auditLoggingEnabled ? '关闭审计日志记录' : '开启审计日志记录'"
            @click="toggleAuditLogging"
          >
            {{ auditLoggingEnabled ? '关闭日志' : '开启日志' }}
          </el-button>
        </div>
      </div>
    </section>

    <section class="page-section desktop-table">
      <el-table :data="rows" class="audit-table">
          <el-table-column label="操作用户" min-width="120"><template #default="{ row }">{{ row.actorName || '—' }}</template></el-table-column>
          <el-table-column label="事件 ID" min-width="300"><template #default="{ row }"><span class="copyable-value"><span class="mono">{{ row.eventId }}</span><el-button text circle aria-label="复制事件 ID" @click="copyText(row.eventId)"><el-icon><CopyDocument /></el-icon></el-button></span></template></el-table-column>
          <el-table-column label="链路 ID" min-width="300"><template #default="{ row }"><span class="copyable-value"><span class="mono">{{ row.traceId }}</span><el-button text circle aria-label="复制链路 ID" @click="copyText(row.traceId)"><el-icon><CopyDocument /></el-icon></el-button></span></template></el-table-column>
          <el-table-column label="所属应用" min-width="130"><template #default="{ row }">{{ appName(row.appId) }}</template></el-table-column>
          <el-table-column label="事件类型" min-width="110"><template #default="{ row }">{{ eventTypeLabel(row.eventType) }}</template></el-table-column>
          <el-table-column label="操作类型" min-width="100"><template #default="{ row }">{{ actorTypeLabel(row.actorType) }}</template></el-table-column>
          <el-table-column label="目标类型" min-width="100"><template #default="{ row }">{{ targetTypeLabel(row.targetType) }}</template></el-table-column>
          <el-table-column label="目标 ID" min-width="140"><template #default="{ row }"><span class="mono">{{ row.targetId || '—' }}</span></template></el-table-column>
          <el-table-column label="请求结果" width="100"><template #default="{ row }"><StatusTag :status="row.result" /></template></el-table-column>
          <el-table-column label="请求 IP 地址" min-width="170"><template #default="{ row }"><span class="copyable-value"><span class="mono">{{ row.requestIp || '—' }}</span><el-button v-if="row.requestIp" text circle aria-label="复制请求 IP 地址" @click="copyText(row.requestIp)"><el-icon><CopyDocument /></el-icon></el-button></span></template></el-table-column>
          <el-table-column label="请求方法" width="105"><template #default="{ row }"><el-tag v-if="row.method" size="small" effect="plain">{{ row.method }}</el-tag><span v-else>—</span></template></el-table-column>
          <el-table-column prop="operationTime" label="操作时间" min-width="165" />
          <el-table-column label="操作" width="90" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="detail = row">详情</el-button></template></el-table-column>
      </el-table>
      <div class="pagination"><el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total" :page-sizes="[10, 20, 30, 40, 50]" layout="total, sizes, prev, pager, next" @size-change="query.page = 1; load()" @current-change="load" /></div>
    </section>

    <div class="mobile-records"><article v-for="row in rows" :key="row.id" class="mobile-record"><div class="record-head"><span>{{ eventTypeLabel(row.eventType) }}</span><StatusTag :status="row.result" /></div><p>{{ row.actorName }} · {{ appName(row.appId) }}</p><small>{{ row.operationTime }}</small><br><el-button link type="primary" @click="detail = row">查看详情</el-button></article></div>

    <el-dialog v-model="detail" title="审计详情" width="min(920px, 94vw)" align-center>
      <template v-if="detail">
        <div class="detail-head"><StatusTag :status="detail.result" /><h2>{{ eventTypeLabel(detail.eventType) }}</h2></div>
        <el-descriptions :column="2" border>
          <el-descriptions-item label="操作用户">{{ detail.actorName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="所属应用">{{ appName(detail.appId) }}</el-descriptions-item>
          <el-descriptions-item label="事件 ID"><span class="mono">{{ detail.eventId }}</span><el-button text circle aria-label="复制事件 ID" @click="copyText(detail.eventId)"><el-icon><CopyDocument /></el-icon></el-button></el-descriptions-item>
          <el-descriptions-item label="链路 ID"><span class="mono">{{ detail.traceId }}</span><el-button text circle aria-label="复制链路 ID" @click="copyText(detail.traceId)"><el-icon><CopyDocument /></el-icon></el-button></el-descriptions-item>
          <el-descriptions-item label="事件类型">{{ eventTypeLabel(detail.eventType) }}</el-descriptions-item>
          <el-descriptions-item label="操作类型">{{ actorTypeLabel(detail.actorType) }}</el-descriptions-item>
          <el-descriptions-item label="目标类型">{{ targetTypeLabel(detail.targetType) }}</el-descriptions-item>
          <el-descriptions-item label="目标 ID"><span class="mono">{{ detail.targetId || '—' }}</span></el-descriptions-item>
          <el-descriptions-item label="请求结果"><StatusTag :status="detail.result" /></el-descriptions-item>
          <el-descriptions-item label="请求 IP 地址"><span class="mono">{{ detail.requestIp || '—' }}</span><el-button v-if="detail.requestIp" text circle aria-label="复制请求 IP 地址" @click="copyText(detail.requestIp)"><el-icon><CopyDocument /></el-icon></el-button></el-descriptions-item>
          <el-descriptions-item label="请求方法"><el-tag v-if="detail.method" size="small" effect="plain">{{ detail.method }}</el-tag><span v-else>—</span></el-descriptions-item>
          <el-descriptions-item label="请求路径"><span class="mono">{{ detail.path || '—' }}</span></el-descriptions-item>
          <el-descriptions-item label="操作时间">{{ detail.operationTime }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorMessage" label="失败原因" :span="2"><span class="error-message">{{ detail.errorMessage }}</span></el-descriptions-item>
        </el-descriptions>
        <h3>变更内容</h3>
        <div class="diff"><section><header>变更前摘要</header><pre>{{ snapshotJson(detail.before) }}</pre></section><section><header>变更后摘要</header><pre>{{ snapshotJson(detail.after) }}</pre></section></div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.content{padding:24px}.filters{padding:14px;margin-bottom:16px}.main-filter{display:flex;flex-wrap:wrap;align-items:center;gap:10px}.main-filter :deep(.el-input),.main-filter :deep(.el-select){width:160px}.main-filter :deep(.audit-date-range){flex:0 0 300px;width:300px!important;min-width:300px;max-width:300px}.filter-actions{display:flex;align-items:center;gap:10px}.audit-table{width:100%}.audit-table :deep(.copyable-value){display:inline-flex;flex:0 0 auto;align-items:center;justify-content:center;flex-wrap:nowrap;gap:2px;white-space:nowrap}.audit-table :deep(.copyable-value .mono),.audit-table :deep(.copyable-value .el-button){flex:0 0 auto;white-space:nowrap}.pagination{display:flex;justify-content:flex-end;padding:14px 0 0}.record-head{display:flex;justify-content:space-between;gap:12px}.detail-head{margin-bottom:16px}.detail-head h2{display:inline;margin:0 0 0 10px;font-size:18px}.error-message{color:var(--danger)}.diff{display:grid;grid-template-columns:1fr 1fr;gap:12px}.diff section{border:1px solid var(--border);border-radius:5px;overflow:hidden}.diff header{padding:8px 10px;background:#f8fafc;border-bottom:1px solid var(--border)}.diff pre{margin:0;padding:12px;min-height:120px;overflow:auto;background:#fff;font-size:12px;white-space:pre-wrap;word-break:break-word}
@media(max-width:767px){.content{padding:14px}.main-filter{display:grid;grid-template-columns:1fr}.main-filter :deep(.el-input),.main-filter :deep(.el-select),.main-filter :deep(.audit-date-range){width:100%!important}.filter-actions{display:grid;grid-template-columns:1fr 1fr}.desktop-table{display:none}.diff{grid-template-columns:1fr}}
</style>
