<script setup lang="ts">
import { computed } from 'vue'

type TagType = 'success' | 'danger' | 'warning' | 'info'

const props = defineProps<{ status: string }>()

const statusPresets: Record<string, [TagType, string]> = {
  ENABLED: ['success', '启用'],
  DISABLED: ['danger', '禁用'],
  SUCCESS: ['success', '成功'],
  FAILURE: ['danger', '失败'],
  DENIED: ['warning', '拒绝'],
  PENDING: ['warning', '待启用'],
}

const config = computed<[TagType, string]>(() => statusPresets[props.status] ?? ['info', props.status])
</script>
<template><el-tag :type="config[0]" effect="light" size="small">{{ config[1] }}</el-tag></template>
