<script setup lang="ts">
import { reactive, ref } from 'vue'
import { Camera, Loading } from '@element-plus/icons-vue'
import { updateSessionProfile } from '../../api/auth'
import { notify } from '../../utils/notify'
import { roleDisplayName } from '../../utils/role-display'
import { useSessionStore } from '../../stores/session'
import {
  AVATAR_ACCEPT,
  AVATAR_FORMAT_LABEL,
  AVATAR_MAX_BYTES,
  canonicalAvatarMimeType,
  readAvatarAsDataUrl,
} from '../../utils/avatar-upload'

const session = useSessionStore()
const submitting = ref(false)
const avatarSaving = ref(false)
// BFF /me 返回的 SessionUser 不包含 email 字段，因此此处不展示、也不提交邮箱，
// 避免“假邮箱”兜底数据和意外覆盖服务端邮箱。
const form = reactive({
  displayName: session.user?.displayName ?? '',
  gender: (session.user?.gender ?? 0) as 0 | 1 | 2,
})

async function save() {
  if (submitting.value) return
  if (!form.displayName.trim()) {
    notify.warning('请填写显示名称')
    return
  }
  submitting.value = true
  try {
    await updateSessionProfile({ displayName: form.displayName.trim(), gender: form.gender })
    if (session.user) {
      session.user.displayName = form.displayName
      session.user.gender = form.gender
    }
    notify.success('基本资料已保存')
  } catch (reason) {
    notify.apiError(reason, '保存基本资料失败')
  } finally {
    submitting.value = false
  }
}

function avatarFallback() {
  return (session.user?.displayName || session.user?.username || '').slice(0, 1) || '—'
}

async function selectAvatar(event: Event) {
  if (avatarSaving.value) return
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!canonicalAvatarMimeType(file)) {
    notify.warning(`头像仅支持 ${AVATAR_FORMAT_LABEL} 格式`)
    return
  }
  if (file.size > AVATAR_MAX_BYTES) {
    notify.warning('头像不能超过 10 MB')
    return
  }

  const previousAvatar = session.user?.avatarBase64 ?? ''
  avatarSaving.value = true
  try {
    const avatarBase64 = await readAvatarAsDataUrl(file)
    if (session.user) session.user.avatarBase64 = avatarBase64
    await updateSessionProfile({ avatarBase64 })
    notify.success('头像已更新')
  } catch (reason) {
    if (session.user) session.user.avatarBase64 = previousAvatar
    notify.apiError(reason, '头像更新失败')
  } finally {
    avatarSaving.value = false
  }
}

function formatLastLogin(value?: string) {
  return value ? value.replace('T', ' ').slice(0, 19) : '暂无登录记录'
}
</script>

<template>
  <section>
    <div class="identity">
      <el-tooltip content="更新头像">
        <label class="avatar-upload" :class="{ 'is-saving': avatarSaving }">
          <input
            class="avatar-input"
            type="file"
            :disabled="avatarSaving"
            aria-label="更新头像"
            :accept="AVATAR_ACCEPT"
            @change="selectAvatar"
          >
          <span class="avatar-trigger" :class="{ 'is-saving': avatarSaving }">
            <el-avatar :size="58" :src="session.user?.avatarBase64 || undefined">{{ avatarFallback() }}</el-avatar>
            <span class="avatar-mask" aria-hidden="true">
              <el-icon :class="{ 'is-loading': avatarSaving }"><component :is="avatarSaving ? Loading : Camera" /></el-icon>
            </span>
          </span>
        </label>
      </el-tooltip>
      <div>
        <h2>{{ session.user?.username || '—' }}</h2>
        <p>{{ session.user?.appName || '—' }}</p>
        <template v-if="session.user?.roles?.length">
          <el-tag v-for="role in session.user.roles" :key="role" size="small">{{ roleDisplayName(role) }}</el-tag>
        </template>
        <span v-else class="empty-roles">暂无角色</span>
      </div>
    </div>
    <div class="divider" />
    <h3>基本资料</h3>
    <el-form label-position="top" class="form" @submit.prevent="save">
      <el-form-item label="名称" required>
        <el-input v-model="form.displayName" clearable />
      </el-form-item>
      <el-form-item label="性别">
        <el-select v-model="form.gender">
          <el-option label="未知" :value="0" />
          <el-option label="男" :value="1" />
          <el-option label="女" :value="2" />
        </el-select>
      </el-form-item>
      <el-form-item label="上一次登录时间">
        <el-input :model-value="formatLastLogin(session.user?.lastLoginAt)" disabled class="mono" />
      </el-form-item>
      <el-form-item label="账号">
        <el-input :model-value="session.user?.username || '—'" disabled />
      </el-form-item>
      <el-form-item label="所属应用">
        <el-input :model-value="session.user?.appName || '—'" disabled />
      </el-form-item>
    </el-form>
    <el-button type="primary" :loading="submitting" @click="save">保存修改</el-button>
  </section>
</template>

<style scoped>
section {
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 24px;
}

.identity {
  display: flex;
  align-items: center;
  gap: 16px;
}

.avatar-upload {
  position: relative;
  display: block;
  width: 58px;
  height: 58px;
}

.avatar-input {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}

.avatar-trigger {
  position: relative;
  width: 58px;
  height: 58px;
  display: block;
  padding: 0;
  border: 0;
  border-radius: 50%;
  overflow: hidden;
  background: transparent;
  cursor: pointer;
}

.avatar-input:focus-visible + .avatar-trigger {
  outline: 2px solid var(--primary);
  outline-offset: 3px;
}

.avatar-trigger.is-saving {
  cursor: wait;
}

.avatar-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgb(15 23 42 / 58%);
  color: #fff;
  opacity: 0;
  transition: opacity 0.18s ease;
}

.avatar-trigger:hover .avatar-mask,
.avatar-input:focus-visible + .avatar-trigger .avatar-mask,
.avatar-trigger.is-saving .avatar-mask {
  opacity: 1;
}

.identity h2,
.identity p {
  margin: 0;
}

.identity p {
  margin: 5px 0 8px;
  color: var(--text-secondary);
}

.empty-roles {
  color: var(--text-secondary);
  font-size: 12px;
}

.divider {
  height: 1px;
  margin: 24px 0;
  background: var(--border);
}

h3 {
  margin: 0 0 18px;
  font-size: 16px;
}

.form {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 18px;
}

@media (max-width: 600px) {
  section {
    padding: 18px;
  }

  .form {
    grid-template-columns: 1fr;
  }
}
</style>
