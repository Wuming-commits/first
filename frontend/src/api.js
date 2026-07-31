const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api'

async function request(path, options = {}) {
  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers: options.body instanceof FormData
      ? options.headers
      : { 'Content-Type': 'application/json', ...(options.headers || {}) }
  })
  const payload = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(payload.message || response.statusText)
  }
  return payload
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

export function getTemplates(instrumentCode) {
  const suffix = instrumentCode ? `?instrumentCode=${encodeURIComponent(instrumentCode)}` : ''
  return request(`/templates${suffix}`)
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
