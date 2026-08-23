<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { init, use, type EChartsType } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'

use([BarChart, LineChart, PieChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

const props = withDefaults(defineProps<{ option: EChartsOption; height?: number }>(), { height: 280 })

const chartRef = ref<HTMLDivElement>()
const chart = shallowRef<EChartsType>()
let observer: ResizeObserver | undefined

function renderChart() {
  if (!chartRef.value) return
  if (!chart.value) chart.value = init(chartRef.value)
  chart.value.setOption(props.option, true)
}

onMounted(() => {
  renderChart()
  if (chartRef.value) {
    observer = new ResizeObserver(() => chart.value?.resize())
    observer.observe(chartRef.value)
  }
})

watch(() => props.option, renderChart, { deep: true })

onBeforeUnmount(() => {
  observer?.disconnect()
  chart.value?.dispose()
})
</script>

<template>
  <div ref="chartRef" class="echart-panel" :style="{ height: `${height}px` }" />
</template>

<style scoped>
.echart-panel{width:100%;min-width:0}
</style>
