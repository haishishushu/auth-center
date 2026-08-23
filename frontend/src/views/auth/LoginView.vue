<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Lock, User, View, Hide } from '@element-plus/icons-vue'
import { getCaptcha, getCsrf, login } from '../../api/auth'
import { useSessionStore } from '../../stores/session'
import { notify } from '../../utils/notify'

const router = useRouter()
const route = useRoute()
const session = useSessionStore()
const form = reactive({ username: '', password: '', captchaId: '', captchaCode: '' })
const captchaEnabled = ref(true)
const captchaImage = ref('')
const captchaExpiresIn = ref(0)
const loading = ref(false)
const showPassword = ref(false)
let captchaTimer: number | undefined

const captchaSource = computed(() => captchaImage.value ? `data:image/png;base64,${captchaImage.value}` : '')

function clearCaptchaTimer() {
  if (captchaTimer !== undefined) window.clearTimeout(captchaTimer)
  captchaTimer = undefined
}

async function refreshCaptcha() {
  clearCaptchaTimer()
  try {
    const result = await getCaptcha()
    captchaEnabled.value = result.enabled !== false
    form.captchaId = result.captchaId ?? ''
    form.captchaCode = ''
    captchaImage.value = result.imageData ?? ''
    captchaExpiresIn.value = result.expiresIn
    if (captchaEnabled.value && result.expiresIn > 0) {
      captchaTimer = window.setTimeout(() => void refreshCaptcha(), result.expiresIn * 1000)
    }
  } catch (reason) {
    notify.apiError(reason, '获取验证码失败')
  }
}

async function submit() {
  if (!form.username || !form.password) {
    notify.warning('请输入用户名和密码')
    return
  }
  if (captchaEnabled.value && (!form.captchaId || !form.captchaCode)) {
    notify.warning('请输入图形验证码')
    return
  }
  loading.value = true
  try {
    const result = await login({
      username: form.username,
      password: form.password,
      captchaId: captchaEnabled.value ? form.captchaId : undefined,
      captchaCode: captchaEnabled.value ? form.captchaCode : undefined,
    })
    session.setUser(result.user ?? {
      id: '',
      username: form.username,
      displayName: form.username,
      avatarBase64: '',
      appId: '',
      appName: '',
      gender: 0,
      roles: [],
    })
    notify.success('登录成功')
    // redirect 只允许站内路径，拒绝协议相对地址等外站跳转
    const target = String(route.query.redirect || '/dashboard')
    await router.replace(target.startsWith('/') && !target.startsWith('//') ? target : '/dashboard')
  } catch (reason) {
    notify.apiError(reason, '登录失败')
    if (captchaEnabled.value) await refreshCaptcha()
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  try {
    await getCsrf()
    await refreshCaptcha()
  } catch (reason) {
    notify.apiError(reason, '登录初始化失败')
  }
})
onBeforeUnmount(clearCaptchaTimer)
</script>

<template>
  <div class="login-page">
    <main class="login-panel">
      <div class="login-box">
        <div class="security-mark" aria-hidden="true"><el-icon><Lock /></el-icon></div>
        <p class="kicker">管理员登录</p>
        <h2>欢迎回来</h2>
        <p class="intro">请使用管理账号继续访问 Auth Center</p>
        <el-form label-position="top" @submit.prevent="submit">
          <el-form-item label="用户名"><el-input v-model="form.username" size="large" autocomplete="username" :prefix-icon="User" clearable /></el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" size="large" autocomplete="current-password" :type="showPassword ? 'text' : 'password'" :prefix-icon="Lock">
              <template #suffix><el-button text circle :aria-label="showPassword ? '隐藏密码' : '显示密码'" @click="showPassword = !showPassword"><el-icon><component :is="showPassword ? Hide : View" /></el-icon></el-button></template>
            </el-input>
          </el-form-item>
          <el-form-item v-if="captchaEnabled" label="图形验证码">
            <div class="captcha-row">
              <el-input v-model="form.captchaCode" size="large" maxlength="4" autocomplete="one-time-code" clearable @keyup.enter="submit" />
              <button class="captcha" type="button" aria-label="刷新验证码" @click="refreshCaptcha">
                <img v-if="captchaSource" :src="captchaSource" alt="图形验证码，点击刷新" />
                <span v-else>加载中</span>
              </button>
            </div>
            <p class="captcha-hint">验证码 {{ captchaExpiresIn }} 秒内有效，点击图片可刷新</p>
          </el-form-item>
          <el-button type="primary" native-type="submit" size="large" :loading="loading" class="submit">登录</el-button>
        </el-form>
      </div>
    </main>
  </div>
</template>

<style scoped>
.login-page{display:grid;min-height:100vh;min-height:100svh;padding:48px 24px;place-items:center;background:#fff}.login-panel{display:grid;width:100%;place-items:center}.login-box{position:relative;width:min(100%,526px);min-height:636px;padding:38px 45px 44px;overflow:hidden;border:1px solid #dbe4f0;border-radius:12px;background:#fff;box-shadow:0 20px 48px rgb(15 23 42 / 10%)}.login-box::before{position:absolute;top:0;right:0;left:0;height:4px;background:linear-gradient(90deg,#1d4ed8 0%,#2563eb 58%,#93c5fd 100%);content:""}.security-mark{display:grid;width:42px;height:42px;margin-bottom:22px;place-items:center;border:1px solid #bfdbfe;border-radius:10px;background:#eff6ff;color:var(--primary);font-size:21px}.kicker{margin:0 0 10px;color:var(--primary);font-size:14px;font-weight:700;letter-spacing:.08em}.login-box h2{margin:0;font-size:36px;line-height:46px}.intro{margin:8px 0 34px;color:var(--text-secondary);font-size:16px}.login-box :deep(.el-form-item__label){font-size:15px;line-height:24px}.login-box :deep(.el-input__wrapper){min-height:46px}.captcha-row{width:100%;min-width:0;display:grid;grid-template-columns:minmax(0,1fr) 148px;gap:12px}.captcha{width:148px;min-width:0;max-width:100%;height:46px;box-sizing:border-box;padding:0;border:1px solid var(--border-strong);border-radius:5px;background:#f8fafc;cursor:pointer;overflow:hidden}.captcha img{display:block;width:100%;max-width:100%;height:100%;max-height:100%;object-fit:contain}.captcha-hint{margin:6px 0 0;color:var(--text-secondary);font-size:13px}.submit{width:100%;height:48px;font-size:16px}.el-form-item{margin-bottom:22px}
@media(max-width:600px){.login-page{padding:32px 22px}.login-box{width:100%;padding:36px 28px 40px}.login-box h2{font-size:32px;line-height:42px}.captcha-row{grid-template-columns:minmax(0,1fr) 132px;gap:10px}.captcha{width:132px}}
</style>
