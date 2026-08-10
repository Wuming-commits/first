<script setup>
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { AlertTriangle, FlaskConical, LogIn } from 'lucide-vue-next'
import { login } from '../api'
import { setAuth } from '../store/auth'

const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')
const busy = ref(false)
const error = ref('')

async function submit() {
  if (!username.value || !password.value) {
    error.value = '请输入用户名和密码'
    return
  }
  busy.value = true
  error.value = ''
  try {
    const data = await login(username.value, password.value)
    setAuth(data.token, data.user)
    const redirect = route.query.redirect || '/'
    router.push(redirect)
  } catch (err) {
    error.value = err.message || '登录失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="auth">
    <div class="auth-card">
      <div class="auth-brand">
        <span class="auth-mark"><FlaskConical :size="26" /></span>
        <div>
          <p class="eyebrow">B/S 电子记录系统</p>
          <h1>实验测试仪器原始数据处理</h1>
        </div>
      </div>

      <p class="auth-hint">
        调试账号：tester / reviewer / admin（初始密码与用户名相同）
      </p>

      <form class="auth-form" @submit.prevent="submit">
        <label class="field">
          <span>用户名</span>
          <input v-model="username" autocomplete="username" placeholder="tester" />
        </label>
        <label class="field">
          <span>密码</span>
          <input v-model="password" type="password" autocomplete="current-password" placeholder="••••••" />
        </label>

        <div v-if="error" class="message danger"><AlertTriangle :size="18" />{{ error }}</div>

        <button class="btn btn-primary btn-block" type="submit" :disabled="busy">
          <LogIn :size="18" />{{ busy ? '登录中…' : '登录' }}
        </button>
      </form>

      <p class="auth-foot">© 中国地质科学院 · 国家地质实验测试中心</p>
    </div>
  </div>
</template>
