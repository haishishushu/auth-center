<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { DocumentChecked, Grid, Key, Lock } from '@element-plus/icons-vue'
import type { EChartsOption } from 'echarts'
import { getDashboardSummary } from '../../api/admin'
import type { DashboardSummary } from '../../types/models'
import { notify } from '../../utils/notify'
import { createLatestRequestGuard } from '../../utils/latest-request'
import EChartPanel from '../../components/EChartPanel.vue'

const loading = ref(false)
const loadGuard = createLatestRequestGuard()
const summary = ref<DashboardSummary>({
  applicationTotal: 0,
  enabledApplicationTotal: 0,
  disabledApplicationTotal: 0,
  apiKeyTotal: 0,
  disabledApiKeyTotal: 0,
  auditTotal: 0,
  failureAuditTotal: 0,
  loginFailureTotal: 0,
  trend: [],
  ranking: [],
})
const range = ref<'today' | '7d' | '30d'>('today')
const customDateRange = ref<string[]>([])
const chartPalette = ['#2563eb', '#0f8f92', '#64748b']
const stats = computed(() => [
  { label: '审计事件', value: summary.value.auditTotal.toLocaleString(), sub: `${summary.value.failureAuditTotal} 条失败`, icon: DocumentChecked },
  { label: '业务应用', value: summary.value.applicationTotal, sub: `${summary.value.enabledApplicationTotal} 个启用`, icon: Grid },
  { label: 'API Key 数量', value: summary.value.apiKeyTotal.toLocaleString(), sub: '跨业务应用累计', icon: Key },
  { label: '登录失败事件', value: summary.value.loginFailureTotal.toLocaleString(), sub: '累计登录尝试失败', icon: Lock },
])
const presetRangeDays = computed(() => range.value === 'today' ? 1 : range.value === '7d' ? 7 : 30)
const rangeDays = computed(() => {
  if (customDateRange.value.length !== 2) return presetRangeDays.value
  const [start, end] = customDateRange.value.map((value) => new Date(`${value}T00:00:00`))
  return Math.max(1, Math.min(90, Math.floor((end!.getTime() - start!.getTime()) / 86_400_000) + 1))
})
function formatDate(date: Date) {
  return `${date.getMonth() + 1}月${date.getDate()}日`
}

function localDateKey(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

function handlePresetChange() {
  customDateRange.value = []
}

const isHourlyView = computed(() => range.value === 'today' && customDateRange.value.length !== 2)
const rangeStart = computed(() => {
  if (customDateRange.value.length === 2) return new Date(`${customDateRange.value[0]}T00:00:00`)
  const date = new Date()
  date.setHours(0, 0, 0, 0)
  date.setDate(date.getDate() - rangeDays.value + 1)
  return date
})
const rangeEnd = computed(() => {
  if (customDateRange.value.length === 2) {
    const date = new Date(`${customDateRange.value[1]}T00:00:00`)
    date.setHours(23, 59, 59, 999)
    return date
  }
  const date = new Date()
  date.setHours(23, 59, 59, 999)
  return date
})
const timelineLabels = computed(() => {
  if (isHourlyView.value) return Array.from({ length: 24 }, (_, hour) => `${String(hour).padStart(2, '0')}:00`)
  return Array.from({ length: rangeDays.value }, (_, index) => {
    const date = new Date(rangeStart.value)
    date.setDate(date.getDate() + index)
    return formatDate(date)
  })
})
const timelineKeys = computed(() => {
  if (isHourlyView.value) {
    return Array.from({ length: 24 }, (_, hour) => `${localDateKey(rangeStart.value)}T${String(hour).padStart(2, '0')}:00:00`)
  }
  return Array.from({ length: rangeDays.value }, (_, index) => {
    const date = new Date(rangeStart.value)
    date.setDate(date.getDate() + index)
    return `${localDateKey(date)}T00:00:00`
  })
})
const callSeries = computed(() => {
  const applications = new Map(summary.value.trend.map((item) => [item.appId, item.appName]))
  const bucketIndexes = new Map(timelineKeys.value.map((key, index) => [key, index]))
  const valuesByApp = new Map<string, number[]>()
  for (const appId of applications.keys()) {
    valuesByApp.set(appId, Array.from({ length: timelineKeys.value.length }, () => 0))
  }
  for (const point of summary.value.trend) {
    const index = bucketIndexes.get(point.bucket)
    if (index !== undefined) valuesByApp.get(point.appId)![index] = point.count
  }
  return [...applications].map(([appId, name]) => {
    const values = valuesByApp.get(appId)!
    return { name, values, total: values.reduce((sum, value) => sum + value, 0) }
  })
})
const totalCalls = computed(() => callSeries.value.reduce((sum, item) => sum + item.total, 0))
const activeCallApps = computed(() => callSeries.value.filter((item) => item.total > 0).length)
const timelineTotals = computed(() => timelineLabels.value.map((_, index) => callSeries.value.reduce((sum, item) => sum + item.values[index]!, 0)))
const peakIndex = computed(() => timelineTotals.value.reduce((peak, value, index, values) => value > values[peak]! ? index : peak, 0))
const peakLabel = computed(() => timelineTotals.value.length ? `${timelineLabels.value[peakIndex.value]} · ${timelineTotals.value[peakIndex.value]!.toLocaleString()} 次` : '暂无数据')
const callRanking = computed(() => [...callSeries.value].sort((left, right) => right.total - left.total))
const mostCalledApp = computed(() => summary.value.ranking[0])
const risks = computed(() => [
  {
    label: '三方调用最多应用',
    value: mostCalledApp.value?.appName ?? '暂无',
    detail: mostCalledApp.value ? `${mostCalledApp.value.count.toLocaleString()} 次调用` : '暂无调用记录',
    level: 'success',
    compactValue: true,
  },
  { label: '禁用应用', value: summary.value.disabledApplicationTotal, detail: '当前禁用数量', level: summary.value.disabledApplicationTotal ? 'warning' : 'success' },
  { label: '禁用 API Key', value: summary.value.disabledApiKeyTotal, detail: '当前禁用数量', level: summary.value.disabledApiKeyTotal ? 'warning' : 'success' },
  { label: '失败审计事件', value: summary.value.failureAuditTotal, detail: '累计失败数量', level: summary.value.failureAuditTotal ? 'danger' : 'success' },
])
const callChartOption = computed<EChartsOption>(() => ({
  color: chartPalette,
  tooltip: { trigger: 'axis', axisPointer: { type: 'line' }, valueFormatter: (value) => `${value} 条` },
  legend: { top: 0, left: 0, icon: 'circle', itemWidth: 8, itemHeight: 8, textStyle: { color: '#64748b', fontSize: 12 } },
  grid: { top: 44, right: 10, bottom: 4, left: 8, containLabel: true },
  xAxis: { type: 'category', boundaryGap: false, data: timelineLabels.value, axisLine: { lineStyle: { color: '#dbe3ef' } }, axisTick: { show: false }, axisLabel: { color: '#94a3b8', fontSize: 11, margin: 12, interval: isHourlyView.value ? 2 : 'auto' } },
  yAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { color: '#eef2f7', type: 'dashed' } }, axisLine: { show: false }, axisTick: { show: false }, axisLabel: { color: '#94a3b8', fontSize: 11 } },
  series: callSeries.value.map((item) => ({ name: item.name, type: 'line', smooth: 0.32, showSymbol: false, lineStyle: { width: 3 }, emphasis: { focus: 'series' }, data: item.values })),
}))

function formatUtcDateTime(value: Date) {
  return value.toISOString().slice(0, 19)
}

async function load() {
  const ticket = loadGuard.begin()
  loading.value = true
  try {
    const result = await getDashboardSummary({
      fromTime: formatUtcDateTime(rangeStart.value),
      toTime: formatUtcDateTime(rangeEnd.value),
      bucket: isHourlyView.value ? 'HOUR' : 'DAY',
      timezoneOffsetMinutes: -new Date().getTimezoneOffset(),
    })
    if (loadGuard.isCurrent(ticket)) summary.value = result
  } catch (reason) {
    if (loadGuard.isCurrent(ticket)) notify.apiError(reason, '加载工作台数据失败')
  } finally {
    if (loadGuard.isCurrent(ticket)) loading.value = false
  }
}

watch(
  () => [range.value, ...customDateRange.value],
  () => { void load() },
  { immediate: true },
)
</script>

<template>
  <div>
    <div v-loading="loading" class="dashboard">
      <section class="stats">
        <article v-for="item in stats" :key="item.label" class="stat page-section">
          <el-icon><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
          <strong>{{ item.value }}</strong>
          <small>{{ item.sub }}</small>
        </article>
      </section>

      <section class="risk-grid">
        <article v-for="item in risks" :key="item.label" class="risk-card page-section">
          <i class="risk-dot" :class="item.level" />
          <span>{{ item.label }}</span>
          <el-tooltip
            :content="String(item.value)"
            :disabled="!item.compactValue"
            placement="top"
            :show-after="200"
          >
            <strong :class="{ 'application-name': item.compactValue }">{{ item.value }}</strong>
          </el-tooltip>
          <small>{{ item.detail }}</small>
        </article>
      </section>

      <section class="call-analytics page-section">
        <header class="analytics-head">
          <div><p class="overline">审计观测</p><h3>审计事件趋势</h3></div>
          <div class="analytics-filters"><el-radio-group v-model="range" size="small" aria-label="调用数据时间范围" @change="handlePresetChange"><el-radio-button value="today">今日</el-radio-button><el-radio-button value="7d">近 7 日</el-radio-button><el-radio-button value="30d">近 30 日</el-radio-button></el-radio-group><el-date-picker v-model="customDateRange" type="daterange" value-format="YYYY-MM-DD" format="MM月DD日" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" :clearable="true" size="small" aria-label="自定义调用日期范围" /></div>
        </header>
        <div class="analytics-body">
          <EChartPanel :option="callChartOption" :height="300" />
          <aside class="call-summary">
            <div class="summary-metrics"><span>累计事件<strong>{{ totalCalls.toLocaleString() }}</strong></span><span>活跃应用<strong>{{ activeCallApps }}</strong></span></div>
            <p class="peak-hour">峰值时段 <strong>{{ peakLabel }}</strong></p>
            <div class="ranking-head"><span>应用事件排名</span><small>事件数量</small></div>
            <ol class="call-ranking"><li v-for="(item, index) in callRanking.slice(0, 3)" :key="item.name"><i>{{ index + 1 }}</i><span>{{ item.name }}</span><strong>{{ item.total.toLocaleString() }}</strong></li></ol>
          </aside>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.dashboard{padding:24px;display:grid;gap:18px}.overline{margin:0;color:var(--text-secondary);font-size:12px;line-height:18px}.stats{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:14px}.stat{min-height:132px;padding:18px;border-radius:6px;background:#fff;text-align:left;display:grid;grid-template-columns:44px 1fr;gap:8px 12px;align-items:center}.stat>.el-icon{grid-row:1/4;width:44px;height:44px;display:grid;place-items:center;border-radius:6px;background:#eff6ff;color:var(--primary);font-size:22px}.stat span{color:var(--text-secondary)}.stat strong{font-size:28px;line-height:34px}.stat small{color:var(--text-secondary)}.risk-grid{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:14px}.risk-card{min-height:84px;padding:16px;background:#fff;text-align:left;display:grid;grid-template-columns:10px minmax(0,1fr) auto;gap:6px 10px;align-items:center}.risk-dot{width:8px;height:8px;border-radius:50%;background:var(--info)}.risk-dot.success{background:var(--success)}.risk-dot.warning{background:var(--warning)}.risk-dot.danger{background:var(--danger)}.risk-card strong{max-width:130px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:24px}.risk-card strong.application-name{font-size:17px;line-height:22px}.risk-card small{grid-column:2/4;color:var(--text-secondary)}.call-analytics{padding:20px 22px}.analytics-head{display:flex;align-items:center;justify-content:space-between;gap:16px;margin-bottom:12px}.analytics-head h3{margin:2px 0 0;font-size:17px;line-height:24px}.analytics-filters{display:flex;align-items:center;justify-content:flex-end;gap:10px}.analytics-filters :deep(.el-date-editor){width:240px}.analytics-body{display:grid;grid-template-columns:minmax(0,1fr) 260px;gap:22px;align-items:stretch}.call-summary{padding:12px 0 4px;border-left:1px solid var(--border)}.summary-metrics{display:grid;grid-template-columns:1fr 1fr;margin:0 0 16px}.summary-metrics span{padding:0 16px;color:var(--text-secondary);font-size:12px}.summary-metrics span+span{border-left:1px solid var(--border)}.summary-metrics strong{display:block;margin-top:5px;color:var(--text-primary);font-size:23px;line-height:28px;font-variant-numeric:tabular-nums}.peak-hour{margin:0 16px 18px;padding:10px 12px;border-radius:5px;background:#f3f8ff;color:var(--text-secondary);font-size:12px}.peak-hour strong{display:block;margin-top:4px;color:var(--primary);font-size:14px}.ranking-head{display:flex;justify-content:space-between;margin:0 16px 6px;color:var(--text-secondary);font-size:12px}.call-ranking{display:grid;gap:3px;margin:0;padding:0;list-style:none}.call-ranking li{display:grid;grid-template-columns:22px minmax(0,1fr) auto;align-items:center;gap:8px;padding:8px 16px}.call-ranking li:nth-child(1){background:#f7faff}.call-ranking i{width:18px;height:18px;display:grid;place-items:center;border-radius:4px;background:#edf4ff;color:var(--primary);font-size:11px;font-style:normal;font-weight:700}.call-ranking span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:13px}.call-ranking strong{font-size:13px;font-variant-numeric:tabular-nums}.call-ranking strong::after{content:' 次';margin-left:2px;color:var(--text-secondary);font-size:11px;font-weight:400}
@media(max-width:900px){.analytics-head{align-items:flex-start;flex-direction:column}.analytics-filters{justify-content:flex-start;flex-wrap:wrap}.analytics-body{grid-template-columns:1fr}.call-summary{display:grid;grid-template-columns:1fr 1fr;border-top:1px solid var(--border);border-left:0;padding-top:18px}.summary-metrics{margin:0}.peak-hour{margin-bottom:0}.ranking-head,.call-ranking{grid-column:1/3}.ranking-head{margin-top:18px}}@media(max-width:640px){.dashboard{padding:14px;gap:14px}.call-analytics{padding:16px}.stats,.risk-grid{grid-template-columns:1fr}.stat{min-height:102px}.analytics-filters{width:100%}.analytics-filters :deep(.el-date-editor){width:100%}.analytics-body :deep(.echart-panel){height:260px!important}.call-summary{grid-template-columns:1fr}.summary-metrics{grid-column:1}.ranking-head,.call-ranking{grid-column:1}.ranking-head{margin-top:14px}.section-head{align-items:center}.section-head :deep(.el-button span){font-size:12px}}
</style>
