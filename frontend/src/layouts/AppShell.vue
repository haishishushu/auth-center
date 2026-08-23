<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { DataAnalysis, SetUp, Memo, Fold, Expand, Refresh, Moon, Sunny, Avatar, ArrowDown, Menu as MenuIcon } from '@element-plus/icons-vue'
import { useSessionStore } from '../stores/session'
import { logout } from '../api/auth'

const route = useRoute(); const router = useRouter(); const session = useSessionStore()
const collapsed = ref(false); const mobileOpen = ref(false)
const refreshing = ref(false); const themeSwitching = ref(false)
type Theme = 'light' | 'dark'
const themeStorageKey = 'auth-center.theme'
const theme = ref<Theme>(localStorage.getItem(themeStorageKey) === 'dark' ? 'dark' : 'light')
const title = computed(() => String(route.meta.title || 'Auth Center'))
const breadcrumbs = computed(() => {
  if (route.path.startsWith('/apps/')) return [{ label: '应用管理', path: '/apps' }, { label: title.value }]
  if (route.path.startsWith('/profile/')) return [{ label: '个人中心', path: '/profile/basic' }, { label: title.value }]
  return [{ label: title.value }]
})
const nav = [
  { path: '/dashboard', label: '工作台', icon: DataAnalysis },
  { path: '/apps', label: '应用管理', icon: SetUp }, { path: '/audit-logs', label: '审计日志', icon: Memo },
]
const currentNavIcon = computed(() =>
  nav.find((item) => route.path === item.path || route.path.startsWith(`${item.path}/`))?.icon ?? MenuIcon,
)
async function onCommand(command: string) {
  if (command === 'profile') await router.push('/profile/basic')
  if (command === 'logout') {
    try {
      await logout()
    } catch {
      // 后端登出失败也要本地清除会话并回到登录页，避免残留本地登录态
    }
    session.setUser(null)
    await router.replace('/login')
  }
}
function applyTheme(value: Theme) { document.documentElement.dataset.theme = value; localStorage.setItem(themeStorageKey, value) }
function refreshCurrentPage() { if (refreshing.value) return; refreshing.value = true; window.setTimeout(() => router.go(0), 260) }
function toggleTheme() {
  if (themeSwitching.value) return
  themeSwitching.value = true
  document.documentElement.classList.add('theme-transition')
  theme.value = theme.value === 'light' ? 'dark' : 'light'
  applyTheme(theme.value)
  window.setTimeout(() => { document.documentElement.classList.remove('theme-transition'); themeSwitching.value = false }, 420)
}
applyTheme(theme.value)
</script>

<template>
  <div class="shell" :class="{ collapsed }">
    <aside class="sidebar">
      <div class="brand"><img class="brand-mark" src="/favicon.svg" alt="" aria-hidden="true" /><div class="brand-copy"><strong>鉴权中台服务</strong></div></div>
      <el-menu router :default-active="route.path" :collapse="collapsed">
        <el-menu-item v-for="item in nav" :key="item.path" :index="item.path"><el-icon><component :is="item.icon" /></el-icon><template #title>{{ item.label }}</template></el-menu-item>
      </el-menu>
      <span class="version">v0.1.0</span>
    </aside>
    <div class="main-column">
      <header class="topbar">
        <el-tooltip :content="collapsed ? '展开导航' : '收起导航'"><el-button class="desktop-toggle" text circle :aria-label="collapsed ? '展开导航' : '收起导航'" @click="collapsed=!collapsed"><el-icon><component :is="collapsed ? Expand : Fold" /></el-icon></el-button></el-tooltip>
        <el-button class="mobile-toggle" text circle aria-label="打开导航" @click="mobileOpen=true"><el-icon><component :is="currentNavIcon" /></el-icon></el-button>
        <nav class="breadcrumbs" aria-label="当前路径"><template v-for="(item,index) in breadcrumbs" :key="item.label"><button v-if="item.path" class="breadcrumb-link" type="button" @click="router.push(item.path)">{{ item.label }}</button><span v-else class="breadcrumb-current">{{ item.label }}</span><span v-if="index<breadcrumbs.length-1" class="breadcrumb-separator">/</span></template></nav><div class="top-spacer" />
        <el-tooltip content="刷新当前页面"><el-button class="toolbar-action refresh-button" :class="{ 'is-refreshing': refreshing }" text circle aria-label="刷新当前页面" @click="refreshCurrentPage"><el-icon><Refresh /></el-icon></el-button></el-tooltip>
        <el-tooltip :content="theme === 'light' ? '切换深色主题' : '切换浅色主题'"><el-button class="toolbar-action theme-button" :class="{ 'is-switching': themeSwitching }" text circle :aria-label="theme === 'light' ? '切换深色主题' : '切换浅色主题'" @click="toggleTheme"><el-icon><Transition name="theme-icon" mode="out-in"><component :is="theme === 'light' ? Moon : Sunny" :key="theme" /></Transition></el-icon></el-button></el-tooltip>
        <el-dropdown @command="onCommand"><button class="user-menu"><el-avatar class="avatar" :size="28" :src="session.user?.avatarBase64 || undefined"><Avatar /></el-avatar><span class="user-name">{{ session.user?.displayName || session.user?.username || '—' }}</span><el-icon><ArrowDown /></el-icon></button><template #dropdown><el-dropdown-menu><el-dropdown-item command="profile">个人中心</el-dropdown-item><el-dropdown-item divided command="logout">退出登录</el-dropdown-item></el-dropdown-menu></template></el-dropdown>
      </header>
      <main><router-view /></main>
    </div>
    <el-drawer v-model="mobileOpen" direction="ltr" size="280px" :with-header="false"><div class="brand mobile-brand"><img class="brand-mark" src="/favicon.svg" alt="" aria-hidden="true" /><div class="brand-copy"><strong>鉴权中台服务</strong></div></div><el-menu router :default-active="route.path" @select="mobileOpen=false"><el-menu-item v-for="item in nav" :key="item.path" :index="item.path"><el-icon><component :is="item.icon" /></el-icon><span>{{ item.label }}</span></el-menu-item></el-menu></el-drawer>
  </div>
</template>

<style scoped>
.shell{min-height:100vh;padding-left:var(--sidebar-width);transition:.2s}.sidebar{position:fixed;z-index:20;inset:0 auto 0 0;width:var(--sidebar-width);display:flex;flex-direction:column;background:var(--bg-surface);border-right:1px solid var(--border);transition:.2s}.brand{height:64px;padding:0 16px;display:flex;align-items:center;gap:10px}.brand-mark{width:28px;height:28px;display:block;flex:none;object-fit:contain}.brand-copy{display:flex;flex-direction:column;white-space:nowrap;overflow:hidden}.brand-copy strong{font-size:15px}.brand-copy span{font-size:11px;color:var(--text-secondary)}.sidebar .el-menu{border:0;padding:8px}.sidebar :deep(.el-menu-item){height:44px;border-radius:5px;margin-bottom:3px}.sidebar :deep(.el-menu-item.is-active){position:relative;background:var(--primary-soft)}.sidebar :deep(.el-menu-item.is-active)::before{content:"";position:absolute;left:-8px;width:3px;height:24px;background:var(--primary)}.version{margin-top:auto;padding:18px 24px;color:var(--text-secondary);font-size:12px}.main-column{min-width:0}.topbar{height:var(--topbar-height);padding:0 18px;display:flex;align-items:center;gap:10px;background:var(--bg-surface);border-bottom:1px solid var(--border)}.breadcrumbs{display:flex;align-items:center;gap:8px;min-width:0;font-weight:500;white-space:nowrap}.breadcrumb-link{padding:0;border:0;background:transparent;color:var(--text-regular);font:inherit;cursor:pointer}.breadcrumb-link:hover{color:var(--primary)}.breadcrumb-current{color:var(--primary)}.breadcrumb-separator{color:var(--text-secondary)}.top-spacer{flex:1}.toolbar-action{transition:background-color .18s ease,color .18s ease,transform .18s ease}.toolbar-action:hover{background:var(--primary-soft);color:var(--primary);transform:translateY(-1px)}.toolbar-action:active{transform:scale(.9)}.refresh-button.is-refreshing{pointer-events:none}.refresh-button.is-refreshing .el-icon{animation:refresh-spin .65s linear infinite}.theme-button.is-switching .el-icon{animation:theme-pulse .42s ease}.theme-icon-enter-active,.theme-icon-leave-active{transition:opacity .16s ease,transform .16s ease}.theme-icon-enter-from{opacity:0;transform:rotate(-25deg) scale(.65)}.theme-icon-leave-to{opacity:0;transform:rotate(25deg) scale(.65)}.user-menu{height:36px;padding:0 4px;border:0;background:transparent;display:flex;align-items:center;gap:8px;color:var(--text-primary);cursor:pointer}.avatar{flex:none;background:var(--primary-soft);color:var(--primary)}.avatar svg{width:16px;height:16px}.collapsed{padding-left:64px}.collapsed .sidebar{width:64px}.collapsed .brand{padding:0 18px}.collapsed .brand-copy,.collapsed .version{display:none}.mobile-toggle{display:none}.mobile-brand{margin-bottom:8px}@keyframes refresh-spin{to{transform:rotate(360deg)}}@keyframes theme-pulse{50%{transform:scale(.82)}}
@media(max-width:991px){.shell,.collapsed{padding-left:0}.sidebar{display:none}.desktop-toggle{display:none}.mobile-toggle{display:inline-flex}.user-name{display:none}.topbar{padding:0 12px}}
</style>