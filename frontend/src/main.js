import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { authState } from './store/auth'
import { getHealth } from './api'
import './styles.css'

/**
 * 应用启动时做一次轻量会话校验：若本地存在 token，则请求 /api/health。
 * 当 token 已过期/无效时，api.js 的拦截器会收到 401 并清除登录态、跳转登录页，
 * 从而避免停留在“已登录”界面（顶栏显示用户名但下拉为空、导入报 Forbidden）的卡死状态。
 * 未携带 token 或 token 仍然有效时不做任何跳转。
 */
async function validateSession() {
  if (!authState.token) {
    return
  }
  try {
    await getHealth()
  } catch {
    // 401 已由 api.js 统一处理（清除登录态并跳转 /login）；
    // 其它异常（如网络错误）不强制登出，保持现有交互。
  }
}

async function bootstrap() {
  await validateSession()
  createApp(App).use(router).mount('#app')
}

bootstrap()
