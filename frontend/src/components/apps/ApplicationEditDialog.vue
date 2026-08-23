<script setup lang="ts">
import { reactive, watch } from 'vue'
import { notify } from '../../utils/notify'

interface ApplicationFormSource {
  name: string
  code: string
  description: string
}

const props = defineProps<{
  application?: ApplicationFormSource
  loading?: boolean
}>()

const visible = defineModel<boolean>({ default: false })
const emit = defineEmits<{
  save: [payload: { name: string; description: string }]
}>()

const form = reactive({ name: '', description: '' })

watch(visible, (opened) => {
  if (!opened || !props.application) return
  form.name = props.application.name
  form.description = props.application.description
})

function submit() {
  const name = form.name.trim()
  if (!name) {
    notify.warning('请输入应用名称')
    return
  }
  emit('save', { name, description: form.description.trim() })
}
</script>

<template>
  <el-dialog
    v-model="visible"
    title="编辑应用"
    width="min(520px, 94vw)"
    align-center
    :close-on-click-modal="!loading"
    :close-on-press-escape="!loading"
  >
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="应用名称" required>
        <el-input v-model="form.name" maxlength="100" show-word-limit clearable />
      </el-form-item>
      <el-form-item label="应用编码">
        <el-input :model-value="application?.code" disabled />
        <p class="hint">应用编码创建后不可修改。</p>
      </el-form-item>
      <el-form-item label="应用描述">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="4"
          maxlength="200"
          show-word-limit
          clearable
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="loading" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="loading" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.hint {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
}
</style>
