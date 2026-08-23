<script setup lang="ts">
defineProps<{ title: string; description?: string }>()
</script>

<template>
  <header class="page-header">
    <div><h1>{{ title }}</h1><p v-if="description">{{ description }}</p></div>
    <div class="page-actions"><slot /></div>
  </header>
</template>

<style scoped>
.page-header{min-height:72px;padding:17px 24px;display:flex;align-items:center;justify-content:space-between;gap:20px;background:#fff;border-bottom:1px solid var(--border)}
h1{margin:0;font-size:24px;line-height:32px;font-weight:600}p{margin:2px 0 0;color:var(--text-secondary);font-size:13px;line-height:20px}.page-actions{display:flex;align-items:center;gap:8px;flex:none}
@media(max-width:767px){.page-header{padding:14px 16px;align-items:flex-start}.page-header h1{font-size:20px}.page-header p{display:none}.page-actions :deep(.el-button span){font-size:0}.page-actions :deep(.el-button .el-icon){font-size:16px;margin:0}}
</style>
