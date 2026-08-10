import { reactive, computed } from 'vue'

const STORAGE_KEY = 'lab-records-auth'

function load() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

const saved = load()
export const authState = reactive({
  token: saved?.token || '',
  user: saved?.user || null
})

function persist() {
  if (authState.token) {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ token: authState.token, user: authState.user }))
  } else {
    localStorage.removeItem(STORAGE_KEY)
  }
}

export function setAuth(token, user) {
  authState.token = token
  authState.user = user
  persist()
}

export function clearAuth() {
  authState.token = ''
  authState.user = null
  persist()
}

export const isAuthenticated = computed(() => !!authState.token)

export function hasRole(...roles) {
  if (!authState.user) return false
  return roles.includes(authState.user.role)
}

export function displayRole(role) {
  return { TESTER: '测试人员', REVIEWER: '复核人员', ADMIN: '系统管理员' }[role] || role
}
