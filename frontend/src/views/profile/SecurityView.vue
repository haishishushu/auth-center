<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { notify } from '../../utils/notify'
import { changeSessionPassword } from '../../api/auth'
import { useSessionStore } from '../../stores/session'

const router = useRouter()
const session = useSessionStore()
const password = reactive({ current: '', next: '', confirm: '' })
const submitting = ref(false)

async function changePassword() {
  if (submitting.value) return
  if (!password.current) {
    notify.warning('请输入当前密码')
    return
  }
  if (password.next.length < 12 || password.next.length > 64) {
    notify.warning('新密码长度必须在 12 至 64 个字符之间')
    return
  }
  if (password.next !== password.confirm) {
    notify.warning('两次输入的新密码必须一致')
    return
  }
  if (password.next === password.current) {
    notify.warning('新密码不能与当前密码相同')
    return
  }

  submitting.value = true
  try {
    await changeSessionPassword({ oldPassword: password.current, newPassword: password.next })
    notify.success('密码已修改，需要重新登录')
    session.setUser(null)
    await router.replace('/login')
  } catch (reason) {
    notify.apiError(reason, '修改密码失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="security">
    <section class="security-section">
      <div class="section-head">
        <h2 class="section-title">修改密码</h2>
        <p class="section-description">定期更换高强度密码，降低账户被盗风险。</p>
      </div>
      <el-form label-position="top" class="password-form" @submit.prevent="changePassword">
        <el-form-item label="当前密码" required>
          <el-input v-model="password.current" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-form-item label="新密码" required>
          <el-input v-model="password.next" type="password" show-password autocomplete="new-password" />
          <p class="hint">12–64 个字符，不能与当前密码相同</p>
        </el-form-item>
        <el-form-item label="确认新密码" required>
          <el-input v-model="password.confirm" type="password" show-password autocomplete="new-password" />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="submitting">修改密码</el-button>
      </el-form>
    </section>
  </div>
</template>

<style scoped>
.security {
  display: grid;
}

.security-section {
  padding: 22px 24px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 6px;
}

.section-head {
  display: grid;
}

.section-title,
.section-description {
  margin: 0;
}

.section-title {
  font-size: 16px;
}

.section-description {
  margin-top: 5px;
  color: var(--text-secondary);
}

.password-form {
  max-width: 480px;
  margin-top: 20px;
}

.hint {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
}

@media (max-width: 600px) {
  .security-section {
    padding: 18px;
  }
}
</style>
