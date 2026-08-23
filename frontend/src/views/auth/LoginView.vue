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
    <div class="login-shell">
      <aside class="product-side" aria-labelledby="product-title">
        <header class="brand-row">
          <div class="brand-identity">
            <img src="/favicon.svg" alt="" />
            <div>
              <strong>AUTH CENTER</strong>
              <span>鉴权中台服务</span>
            </div>
          </div>
          <span class="console-tag">管理控制台</span>
        </header>

        <div class="product-copy">
          <p>统一身份认证与权限管理平台</p>
          <h1 id="product-title">鉴权中台服务</h1>
          <div class="title-rule"></div>
          <span>集中管理用户、角色、应用与访问策略，让每一次访问都有明确身份、授权依据和审计记录。</span>
        </div>

        <section class="access-preview" aria-label="访问校验流程示意">
          <div class="preview-header">
            <div>
              <strong>访问校验流程</strong>
              <span>请求进入业务应用前完成统一校验</span>
            </div>
            <span class="preview-badge">标准流程</span>
          </div>

          <div class="access-flow">
            <div class="flow-step">
              <span class="step-symbol">身</span>
              <div><strong>身份验证</strong><small>确认用户及会话状态</small></div>
            </div>
            <span class="flow-arrow" aria-hidden="true"></span>
            <div class="flow-step">
              <span class="step-symbol">权</span>
              <div><strong>权限决策</strong><small>匹配角色与访问策略</small></div>
            </div>
            <span class="flow-arrow" aria-hidden="true"></span>
            <div class="flow-step">
              <span class="step-symbol">用</span>
              <div><strong>业务放行</strong><small>访问已授权的目标资源</small></div>
            </div>
          </div>

          <div class="audit-status">
            <img src="/favicon.svg" alt="" />
            <div>
              <strong>安全审计已启用</strong>
              <span>登录、授权与关键管理操作均保留审计记录</span>
            </div>
            <span class="running"><i></i>运行中</span>
          </div>
        </section>

        <div class="platform-features" aria-label="平台能力">
          <span><i>✓</i>统一认证入口</span>
          <span><i>✓</i>细粒度权限控制</span>
          <span><i>✓</i>关键操作可追溯</span>
        </div>

        <footer class="product-footer">Auth Center · 内部安全管理平台</footer>
      </aside>

      <main class="login-area">
        <div class="login-context">
          <span>管理员入口</span>
          <small>仅限已授权人员访问</small>
        </div>

        <div class="login-box">
          <div class="login-heading">
            <div class="security-mark" aria-hidden="true"><img src="/favicon.svg" alt="" /></div>
            <div>
              <p class="kicker">管理员登录</p>
              <h2>欢迎回来</h2>
              <p class="intro">请使用管理账号登录鉴权中台</p>
            </div>
          </div>

          <el-form label-position="top" @submit.prevent="submit">
            <el-form-item label="用户名">
              <el-input v-model="form.username" size="large" autocomplete="username" :prefix-icon="User" clearable />
            </el-form-item>
            <el-form-item label="密码">
              <el-input v-model="form.password" size="large" autocomplete="current-password" :type="showPassword ? 'text' : 'password'" :prefix-icon="Lock">
                <template #suffix>
                  <el-button text circle :aria-label="showPassword ? '隐藏密码' : '显示密码'" @click="showPassword = !showPassword">
                    <el-icon><component :is="showPassword ? Hide : View" /></el-icon>
                  </el-button>
                </template>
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

          <div class="login-note">
            <el-icon><Lock /></el-icon>
            <span>系统将记录登录及关键管理操作，请妥善保管账号凭据。</span>
          </div>
        </div>
      </main>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  display: grid;
  min-height: 100vh;
  min-height: 100svh;
  padding: 38px;
  place-items: center;
  background: #eef2f6;
}

.login-shell {
  display: grid;
  width: min(100%, 1280px);
  min-height: min(790px, calc(100svh - 76px));
  overflow: hidden;
  border: 1px solid #d8e1ec;
  border-radius: 20px;
  background: #fff;
  box-shadow: 0 24px 64px rgb(31 50 77 / 14%);
  grid-template-columns: minmax(0, 1.08fr) minmax(480px, .92fr);
  animation: shell-enter .45s ease both;
}

.product-side {
  position: relative;
  display: flex;
  min-width: 0;
  padding: 46px 54px 34px;
  overflow: hidden;
  flex-direction: column;
  color: #eaf2fb;
  background: #102f52;
}


.brand-row {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.brand-identity { display: flex; align-items: center; gap: 13px; }
.brand-identity img { width: 46px; height: 46px; box-shadow: 0 10px 24px rgb(3 17 34 / 18%); }
.brand-identity div { display: grid; gap: 3px; }
.brand-identity strong { font-family: Bahnschrift, "Microsoft YaHei", sans-serif; font-size: 16px; letter-spacing: .13em; }
.brand-identity span { color: #a8bed6; font-size: 11px; letter-spacing: .2em; }
.console-tag { padding: 7px 11px; border: 1px solid rgb(182 208 233 / 24%); border-radius: 5px; color: #bdd0e4; font-size: 11px; }

.product-copy {
  position: relative;
  z-index: 1;
  max-width: 580px;
  margin-top: clamp(62px, 8vh, 100px);
}

.product-copy > p { margin: 0 0 13px; color: #7fb4e8; font-size: 13px; font-weight: 650; letter-spacing: .08em; }
.product-copy h1 { margin: 0; color: #fff; font-family: Bahnschrift, "Microsoft YaHei", sans-serif; font-size: clamp(42px, 3.7vw, 58px); font-weight: 650; letter-spacing: -.035em; line-height: 1.2; }
.title-rule { width: 48px; height: 3px; margin: 22px 0 20px; border-radius: 2px; background: #4a9af0; }
.product-copy > span { display: block; max-width: 550px; color: #adc1d6; font-size: 15px; line-height: 1.9; }

.access-preview {
  position: relative;
  z-index: 1;
  margin-top: clamp(38px, 6vh, 62px);
  padding: 24px;
  border: 1px solid rgb(181 207 233 / 17%);
  border-radius: 14px;
  background: rgb(9 35 62 / 44%);
}

.preview-header { display: flex; align-items: flex-start; justify-content: space-between; }
.preview-header > div { display: grid; gap: 5px; }
.preview-header strong { color: #f1f6fc; font-size: 14px; font-weight: 650; }
.preview-header div span { color: #7792ad; font-size: 11px; }
.preview-badge { padding: 5px 8px; border-radius: 4px; background: rgb(70 145 220 / 14%); color: #8fc2f3; font-size: 10px; }

.access-flow {
  display: grid;
  margin-top: 24px;
  align-items: center;
  grid-template-columns: 1fr 34px 1fr 34px 1fr;
}

.flow-step { display: flex; min-width: 0; align-items: center; gap: 10px; }
.step-symbol { display: grid; width: 34px; height: 34px; flex: 0 0 auto; place-items: center; border: 1px solid rgb(135 184 231 / 23%); border-radius: 7px; background: #173e66; color: #91c7fb; font-size: 13px; font-weight: 700; }
.flow-step div { display: grid; min-width: 0; gap: 3px; }
.flow-step strong { color: #d9e7f5; font-size: 11px; font-weight: 600; }
.flow-step small { overflow: hidden; color: #708ba6; font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.flow-arrow { position: relative; height: 1px; margin: 0 7px; background: #315b83; }
.flow-arrow::after { position: absolute; top: -3px; right: -1px; width: 6px; height: 6px; border-top: 1px solid #5e8ebd; border-right: 1px solid #5e8ebd; content: ""; transform: rotate(45deg); }

.audit-status {
  display: grid;
  margin-top: 24px;
  padding-top: 18px;
  align-items: center;
  border-top: 1px solid rgb(181 207 233 / 11%);
  grid-template-columns: 34px 1fr auto;
  gap: 11px;
}

.audit-status img { width: 34px; height: 34px; border-radius: 8px; }
.audit-status > div { display: grid; gap: 4px; }
.audit-status strong { color: #dbe8f5; font-size: 11px; font-weight: 600; }
.audit-status div span { color: #708aa3; font-size: 9px; }
.running { display: flex; align-items: center; gap: 6px; color: #85d4a0; font-size: 10px; }
.running i { width: 6px; height: 6px; border-radius: 50%; background: #4ade80; box-shadow: 0 0 0 3px rgb(74 222 128 / 9%); }

.platform-features {
  position: relative;
  z-index: 1;
  display: flex;
  margin-top: auto;
  padding-top: 34px;
  flex-wrap: wrap;
  gap: 22px;
  color: #93aac1;
  font-size: 11px;
}

.platform-features span { display: flex; align-items: center; gap: 7px; }
.platform-features i { display: grid; width: 17px; height: 17px; place-items: center; border-radius: 50%; background: rgb(72 150 226 / 14%); color: #79b8f4; font-size: 9px; font-style: normal; }
.product-footer { position: relative; z-index: 1; margin-top: 27px; color: #547493; font-size: 10px; letter-spacing: .08em; }

.login-area {
  display: flex;
  min-width: 0;
  padding: 48px clamp(42px, 5vw, 76px);
  flex-direction: column;
  justify-content: center;
  background: #fff;
}

.login-context {
  display: flex;
  width: min(100%, 470px);
  margin: 0 auto 16px;
  align-items: center;
  justify-content: space-between;
}

.login-context span { color: #35516f; font-size: 12px; font-weight: 650; }
.login-context small { color: #98a6b6; font-size: 10px; }
.login-box { width: min(100%, 470px); margin: 0 auto; }

.login-heading { display: flex; margin-bottom: 34px; align-items: flex-start; gap: 15px; }
.security-mark { display: grid; width: 50px; height: 50px; flex: 0 0 auto; place-items: center; border: 1px solid #cfe0f2; border-radius: 11px; background: #f2f7fc; }
.security-mark img { width: 34px; height: 34px; }
.kicker { margin: 0 0 7px; color: #2869b1; font-size: 12px; font-weight: 700; letter-spacing: .08em; }
.login-box h2 { margin: 0; color: #18212d; font-family: Bahnschrift, "Microsoft YaHei", sans-serif; font-size: 34px; font-weight: 650; letter-spacing: -.035em; line-height: 1.25; }
.intro { margin: 7px 0 0; color: #7f8d9d; font-size: 14px; }

.login-box :deep(.el-form-item__label) { padding-bottom: 7px; color: #3d4c5e; font-size: 14px; font-weight: 600; line-height: 22px; }
.login-box :deep(.el-input__wrapper) { min-height: 50px; border-radius: 7px; background: #fff; box-shadow: 0 0 0 1px #d7dfe8 inset; transition: box-shadow .18s ease; }
.login-box :deep(.el-input__wrapper:hover) { box-shadow: 0 0 0 1px #a9bdd3 inset; }
.login-box :deep(.el-input__wrapper.is-focus) { box-shadow: 0 0 0 1px #3479c5 inset, 0 0 0 3px rgb(52 121 197 / 9%); }
.login-box :deep(.el-input__prefix-inner) { color: #98a5b3; }
.login-box :deep(.el-button.is-text) { color: #738194; }
.login-box :deep(.el-button.is-text:hover) { background: #eef5fc; color: #2869b1; }
.el-form-item { margin-bottom: 21px; }

.captcha-row { display: grid; width: 100%; min-width: 0; grid-template-columns: minmax(0, 1fr) 140px; gap: 11px; }
.captcha { width: 140px; min-width: 0; max-width: 100%; height: 50px; box-sizing: border-box; padding: 0; overflow: hidden; border: 1px solid #d7dfe8; border-radius: 7px; background: #f7f9fb; color: #65768a; cursor: pointer; transition: border-color .18s ease, box-shadow .18s ease; }
.captcha:hover { border-color: #9cb8d5; box-shadow: 0 4px 12px rgb(47 93 140 / 9%); }
.captcha img { display: block; width: 100%; max-width: 100%; height: 100%; max-height: 100%; object-fit: contain; }
.captcha-hint { margin: 7px 0 0; color: #8b98a8; font-size: 12px; }
.submit { width: 100%; height: 50px; margin-top: 3px; border: 0; border-radius: 7px; background: #2d73bd; box-shadow: 0 8px 18px rgb(45 115 189 / 18%); font-size: 15px; font-weight: 650; letter-spacing: .06em; transition: background .18s ease, box-shadow .18s ease; }
.submit:hover { background: #2365a8; box-shadow: 0 10px 22px rgb(45 115 189 / 23%); }

.login-note {
  display: flex;
  margin-top: 25px;
  padding: 15px 16px;
  align-items: flex-start;
  gap: 9px;
  border: 1px solid #e1e7ee;
  border-radius: 7px;
  background: #f8fafc;
  color: #7a8898;
  font-size: 11px;
  line-height: 1.6;
}

.login-note .el-icon { margin-top: 2px; flex: 0 0 auto; color: #4e7eae; font-size: 13px; }

@keyframes shell-enter {
  from { opacity: 0; transform: translateY(10px); }
  to { opacity: 1; transform: translateY(0); }
}

@media (max-width: 1080px) {
  .login-page { padding: 24px; }
  .login-shell { min-height: calc(100svh - 48px); grid-template-columns: minmax(0, .9fr) minmax(450px, 1.1fr); }
  .product-side { padding: 38px 34px 30px; }
  .product-copy { margin-top: 58px; }
  .product-copy h1 { font-size: 44px; }
  .access-flow { grid-template-columns: 1fr 24px 1fr 24px 1fr; }
  .flow-step { display: grid; justify-items: center; gap: 7px; text-align: center; }
  .flow-step div { justify-items: center; }
  .flow-step small { display: none; }
  .login-area { padding-right: 40px; padding-left: 40px; }
}

@media (max-width: 820px) {
  .login-page { display: block; padding: 0; background: #fff; }
  .login-shell { display: block; min-height: 100svh; border: 0; border-radius: 0; box-shadow: none; }
  .product-side { min-height: auto; padding: 28px 24px 36px; }
  .product-copy { margin-top: 48px; }
  .product-copy h1 { font-size: 40px; }
  .product-copy > span { max-width: 560px; }
  .access-preview { display: none; }
  .platform-features { margin-top: 30px; padding-top: 0; gap: 16px; }
  .product-footer { display: none; }
  .login-area { padding: 38px 24px 48px; }
}

@media (max-width: 560px) {
  .product-side { padding: 22px 18px 30px; }
  .brand-identity img { width: 42px; height: 42px; }
  .brand-identity strong { font-size: 14px; }
  .brand-identity span { font-size: 10px; }
  .console-tag { display: none; }
  .product-copy { margin-top: 38px; }
  .product-copy h1 { font-size: 34px; }
  .product-copy > p { font-size: 12px; }
  .product-copy > span { font-size: 13px; line-height: 1.75; }
  .title-rule { margin: 17px 0 15px; }
  .platform-features { display: grid; gap: 10px; }
  .login-area { padding: 32px 18px 40px; }
  .login-context { margin-bottom: 22px; }
  .login-heading { margin-bottom: 30px; }
  .security-mark { width: 46px; height: 46px; }
  .security-mark img { width: 31px; height: 31px; }
  .login-box h2 { font-size: 30px; }
  .intro { font-size: 13px; }
  .captcha-row { grid-template-columns: minmax(0, 1fr) 122px; gap: 9px; }
  .captcha { width: 122px; }
}

@media (max-width: 380px) {
  .captcha-row { grid-template-columns: minmax(0, 1fr) 105px; }
  .captcha { width: 105px; }
}
</style>