<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ChevronsLeft,
  Database,
  FileText,
  FlaskConical,
  GitBranch,
  LayoutDashboard,
  LayoutGrid,
  LogOut,
  RefreshCw,
  Settings2,
  Users
} from 'lucide-vue-next'
import { authState, clearAuth, displayRole, hasRole } from '../store/auth'
import { getHealth } from '../api'

const router = useRouter()
const health = ref(null)
const collapsed = ref(false)

const navItems = [
  { to: '/dashboard', label: '运行态势', icon: LayoutDashboard },
  { to: '/import', label: '数据导入', icon: FileText },
  { to: '/templates', label: '处理模板', icon: Settings2 },
  { to: '/review', label: '结果复核', icon: LayoutGrid },
  { to: '/trace', label: '记录追溯', icon: GitBranch },
  { to: '/reference', label: '基础数据', icon: Users },
  { to: '/icp-import', label: 'ICP 导入', icon: FlaskConical },
  { to: '/icp-report', label: 'ICP 报告', icon: LayoutGrid }
]

const canReview = computed(() => hasRole('REVIEWER', 'ADMIN'))
const canManageTemplates = computed(() => hasRole('ADMIN'))

function visibleItems() {
  return navItems.filter((item) => {
    if (item.to === '/review' && !canReview.value) return false
    if (item.to === '/templates' && !canManageTemplates.value) return false
    return true
  })
}

const loginName = computed(() => authState.user?.username || '未登录')
const displayName = computed(() => authState.user?.displayName || loginName.value)
const userRole = computed(() => displayRole(authState.user?.role))
const initial = computed(() => (displayName.value?.[0] || '?').toUpperCase())

function logout() {
  clearAuth()
  router.push('/login')
}

async function refreshHealth() {
  try {
    health.value = await getHealth()
  } catch {
    health.value = null
  }
}

onMounted(refreshHealth)
</script>

<template>
  <div class="app">
    <header class="topbar">
      <div class="brand">
        <span class="brand-mark"><FlaskConical :size="24" /></span>
        <div class="brand-text">
          <span class="eyebrow">B/S 电子记录系统</span>
          <h1 class="brand-title">实验测试仪器原始数据处理</h1>
        </div>
      </div>

      <div class="topbar-tools">
        <span class="status" :class="{ online: health?.status === 'ok' }">
          <span class="status-dot"></span>
          {{ health?.service || 'backend' }}
        </span>
        <span class="user-chip" :title="displayName">
          <span class="avatar">{{ initial }}</span>
          <span class="user-name">{{ loginName }}</span>
          <span class="role-tag">{{ userRole }}</span>
        </span>
        <button class="btn-icon" type="button" title="刷新状态" @click="refreshHealth">
          <RefreshCw :size="18" />
        </button>
        <button class="btn-ghost" type="button" @click="logout">
          <LogOut :size="18" />退出
        </button>
      </div>
    </header>

    <div class="workspace" :class="{ 'drawer-collapsed': collapsed }">
      <aside class="sidebar" :class="{ collapsed }">
        <div class="drawer-head">
          <span class="drawer-kicker">控制台</span>
          <button class="drawer-toggle" type="button" title="折叠 / 展开导航" @click="collapsed = !collapsed">
            <ChevronsLeft :size="16" />
          </button>
        </div>

        <nav class="nav">
          <RouterLink
            v-for="item in visibleItems()"
            :key="item.to"
            :to="item.to"
            class="nav-link"
            active-class="active">
            <component :is="item.icon" :size="18" />
            <span>{{ item.label }}</span>
          </RouterLink>
        </nav>

        <div class="sidebar-foot">
          <span class="chain-icon"><Database :size="18" /></span>
          <p class="chain-text">文件 · 解析 · 任务 · 模板 · 结果 · 复核</p>
        </div>
      </aside>

      <main class="content">
        <RouterView />
      </main>
    </div>
  </div>
</template>
