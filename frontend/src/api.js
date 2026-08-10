import { authState, clearAuth } from './store/auth'

const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api'

function authHeader() {
  return authState.token ? { Authorization: `Bearer ${authState.token}` } : {}
}

async function request(path, options = {}) {
  const isForm = options.body instanceof FormData
  const headers = isForm
    ? { ...authHeader(), ...(options.headers || {}) }
    : { 'Content-Type': 'application/json', ...authHeader(), ...(options.headers || {}) }
  const response = await fetch(`${API_BASE}${path}`, { ...options, headers })
  if (response.status === 401) {
    clearAuth()
    if (location.pathname !== '/login') {
      location.href = '/login'
    }
    throw new Error('登录已失效，请重新登录')
  }
  const payload = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(payload.message || response.statusText)
  }
  return payload
}

export function login(username, password) {
  return request('/login', { method: 'POST', body: JSON.stringify({ username, password }) })
}

export function getHealth() {
  return request('/health')
}

export function getInstruments() {
  return request('/instruments')
}

export function getSamples() {
  return request('/samples')
}

export function getUsers() {
  return request('/users')
}

export function getTemplates(instrumentCode) {
  const suffix = instrumentCode ? `?instrumentCode=${encodeURIComponent(instrumentCode)}` : ''
  return request(`/templates${suffix}`)
}

export function getTemplateVersions(templateId) {
  return request(`/templates/${templateId}/versions`)
}

export function createTemplateVersion(templateId, contentJson, changeNote) {
  return request(`/templates/${templateId}/versions`, {
    method: 'POST',
    body: JSON.stringify({ contentJson, changeNote })
  })
}

export function getFiles() {
  return request('/files')
}

export function getFile(fileId) {
  return request(`/files/${fileId}`)
}

export function getTasks() {
  return request('/tasks')
}

export function getResults() {
  return request('/results')
}

export function getStats(range = 7) {
  return request(`/stats?range=${encodeURIComponent(range)}`)
}

export function uploadRawFile({ file, instrumentCode, sampleCode, methodName, operator }) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('instrumentCode', instrumentCode)
  formData.append('sampleCode', sampleCode)
  formData.append('methodName', methodName)
  formData.append('operator', operator)
  return request('/imports', { method: 'POST', body: formData })
}

export function createTask(payload) {
  return request('/tasks', { method: 'POST', body: JSON.stringify(payload) })
}

export function reviewResult(resultId, payload) {
  return request(`/results/${resultId}/review`, { method: 'POST', body: JSON.stringify(payload) })
}

export function getFileTrace(fileId) {
  return request(`/trace/files/${fileId}`)
}

export function getResultTrace(resultId) {
  return request(`/trace/results/${resultId}`)
}

/* ===================== ICP-OES（Sr/Si）链路 ===================== */

/**
 * 上传 ICP 测量 CSV（走通用 /api/imports，仪器锁定 ICP-OES-001）。
 * 成功返回 { file, parsedRecords }，file.id 即后续 process 的 csvFileId。
 */
export function uploadIcpCsv({ file, sampleCode, operator }) {
  return uploadRawFile({
    file,
    instrumentCode: 'ICP-OES-001',
    sampleCode,
    methodName: 'ICP_OES',
    operator
  })
}

/** 上传并解析液相标准差 PDF（Si / Sr），返回 { detectionLimit, source, fileIds, details }。 */
export function uploadLiquidStd({ files, instrumentId }) {
  const formData = new FormData()
  files.forEach((f) => formData.append('files', f))
  if (instrumentId) formData.append('instrumentId', instrumentId)
  return request('/reference/liquid-std', { method: 'POST', body: formData })
}

/** 生成 ICP 报告：1 个 CSV + 可选 2 个 PDF（fileIds）。返回 { task, result }。 */
export function createIcpProcess(payload) {
  return request('/icp/process', { method: 'POST', body: JSON.stringify(payload) })
}

/** 获取 ICP 报告（供前端展示）。 */
export function getIcpReport(resultId) {
  return request(`/icp/report/${resultId}`)
}

/** 导出《原始记录表》xlsx（触发浏览器下载）。 */
export async function exportIcpReport(resultId) {
  const token = authState.token ? `Bearer ${authState.token}` : ''
  const response = await fetch(`${API_BASE}/icp/report/${resultId}/export`, {
    headers: token ? { Authorization: token } : {}
  })
  if (!response.ok) {
    throw new Error('导出失败')
  }
  const blob = await response.blob()
  const url = window.URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `ICP_OES_原始记录表_${resultId}.xlsx`
  document.body.appendChild(a)
  a.click()
  a.remove()
  window.URL.revokeObjectURL(url)
}
