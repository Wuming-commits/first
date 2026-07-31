<script setup>
import {
  AlertTriangle,
  CheckCircle2,
  ClipboardCheck,
  Database,
  FileText,
  GitBranch,
  Play,
  RefreshCw,
  Search,
  Upload,
  XCircle
} from 'lucide-vue-next'
import { computed, onMounted, ref, watch } from 'vue'
import {
  createTask,
  getFile,
  getFiles,
  getFileTrace,
  getHealth,
  getInstruments,
  getResultTrace,
  getResults,
  getSamples,
  getTasks,
  getTemplates,
  reviewResult,
  uploadRawFile
} from './api'

const health = ref(null)
const instruments = ref([])
const samples = ref([])
const templates = ref([])
const files = ref([])
const tasks = ref([])
const results = ref([])
const currentFileDetail = ref(null)
const trace = ref(null)
const busy = ref(false)
const notice = ref('')
const error = ref('')

const selectedInstrumentCode = ref('')
const selectedSampleCode = ref('S-001')
const selectedFileId = ref('')
const selectedResultId = ref('')
const methodName = ref('UV_VIS')
const operator = ref('tester')
const reviewer = ref('reviewer')
const selectedUpload = ref(null)
const parameters = ref({
  calibrationFactor: 1,
  concentrationLimit: 1,
  roundingScale: 3
})

const currentTemplate = computed(() => templates.value[0]?.currentVersion || null)
const selectedFile = computed(() => files.value.find((file) => file.id === Number(selectedFileId.value)))
const selectedResult = computed(() => results.value.find((result) => result.id === Number(selectedResultId.value)))
const resultRows = computed(() => selectedResult.value?.result?.rows || [])
const parsedRows = computed(() => currentFileDetail.value?.parsedRecords || [])

const stats = computed(() => [
  { label: '仪器', value: instruments.value.length },
  { label: '文件', value: files.value.length },
  { label: '任务', value: tasks.value.length },
  { label: '结果', value: results.value.length }
])

watch(selectedInstrumentCode, async (code) => {
  if (code) {
    templates.value = await getTemplates(code)
  }
})

watch(selectedFileId, async (fileId) => {
  currentFileDetail.value = fileId ? await getFile(fileId) : null
})

onMounted(loadAll)

async function loadAll() {
  await withBusy(async () => {
    health.value = await getHealth()
    instruments.value = await getInstruments()
    samples.value = await getSamples()
    if (!selectedInstrumentCode.value && instruments.value[0]) {
      selectedInstrumentCode.value = instruments.value[0].code
    }
    templates.value = await getTemplates(selectedInstrumentCode.value)
    files.value = await getFiles()
    tasks.value = await getTasks()
    results.value = await getResults()
    if (!selectedFileId.value && files.value[0]) {
      selectedFileId.value = files.value[0].id
    }
    if (!selectedResultId.value && results.value[0]) {
      selectedResultId.value = results.value[0].id
    }
  }, '数据已刷新')
}

function onFileChange(event) {
  selectedUpload.value = event.target.files?.[0] || null
}

async function submitImport() {
  if (!selectedUpload.value) {
    error.value = '请选择原始文件'
    return
  }
  await withBusy(async () => {
    const response = await uploadRawFile({
      file: selectedUpload.value,
      instrumentCode: selectedInstrumentCode.value,
      sampleCode: selectedSampleCode.value,
      methodName: methodName.value,
      operator: operator.value
    })
    await refreshRecords()
    selectedFileId.value = response.file.id
    currentFileDetail.value = response
  }, '文件已导入')
}

async function runProcess() {
  if (!selectedFileId.value) {
    error.value = '请选择文件'
    return
  }
  await withBusy(async () => {
    const response = await createTask({
      fileId: Number(selectedFileId.value),
      methodName: methodName.value,
      operator: operator.value,
      parameters: {
        calibrationFactor: Number(parameters.value.calibrationFactor),
        concentrationLimit: Number(parameters.value.concentrationLimit),
        roundingScale: Number(parameters.value.roundingScale)
      }
    })
    await refreshRecords()
    selectedResultId.value = response.result.id
  }, '处理结果已生成')
}

async function submitReview(decision) {
  if (!selectedResultId.value) {
    error.value = '请选择结果'
    return
  }
  await withBusy(async () => {
    await reviewResult(selectedResultId.value, {
      reviewer: reviewer.value,
      decision,
      comment: decision === 'approved' ? '复核通过' : '复核退回'
    })
    await refreshRecords()
  }, decision === 'approved' ? '结果已通过复核' : '结果已退回')
}

async function loadTrace(type) {
  await withBusy(async () => {
    trace.value = type === 'result'
      ? await getResultTrace(selectedResultId.value)
      : await getFileTrace(selectedFileId.value)
  }, '追溯链已更新')
}

async function refreshRecords() {
  files.value = await getFiles()
  tasks.value = await getTasks()
  results.value = await getResults()
}

async function withBusy(action, successMessage) {
  busy.value = true
  notice.value = ''
  error.value = ''
  try {
    await action()
    notice.value = successMessage
  } catch (err) {
    error.value = err.message || '操作失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main class="app-shell">
    <header class="topbar">
      <div>
        <p class="eyebrow">B/S 电子记录系统</p>
        <h1>实验测试仪器原始数据处理</h1>
      </div>
      <div class="topbar-actions">
        <span class="status-dot" :class="{ online: health?.status === 'ok' }"></span>
        <span>{{ health?.service || 'backend' }}</span>
        <button class="icon-button" type="button" title="刷新" :disabled="busy" @click="loadAll">
          <RefreshCw :size="18" />
        </button>
      </div>
    </header>

    <section v-if="notice || error" class="message-row">
      <div v-if="notice" class="message success"><CheckCircle2 :size="18" />{{ notice }}</div>
      <div v-if="error" class="message danger"><AlertTriangle :size="18" />{{ error }}</div>
    </section>

    <section class="workspace">
      <aside class="sidebar">
        <div class="metric" v-for="item in stats" :key="item.label">
          <span>{{ item.label }}</span>
          <strong>{{ item.value }}</strong>
        </div>
        <div class="chain">
          <GitBranch :size="18" />
          <span>文件 - 解析 - 任务 - 模板 - 结果 - 复核</span>
        </div>
      </aside>

      <section class="main-grid">
        <section class="panel import-panel">
          <div class="panel-title">
            <FileText :size="20" />
            <h2>数据导入</h2>
          </div>
          <div class="form-grid">
            <label>
              <span>仪器</span>
              <select v-model="selectedInstrumentCode">
                <option v-for="instrument in instruments" :key="instrument.code" :value="instrument.code">
                  {{ instrument.code }} · {{ instrument.name }}
                </option>
              </select>
            </label>
            <label>
              <span>样品</span>
              <input v-model="selectedSampleCode" list="sample-options" />
              <datalist id="sample-options">
                <option v-for="sample in samples" :key="sample.sampleCode" :value="sample.sampleCode" />
              </datalist>
            </label>
            <label>
              <span>方法</span>
              <input v-model="methodName" />
            </label>
            <label>
              <span>操作员</span>
              <input v-model="operator" />
            </label>
          </div>
          <div class="file-row">
            <input type="file" accept=".csv,.txt,.xls,.xlsx" @change="onFileChange" />
            <button type="button" class="primary-button" :disabled="busy" @click="submitImport">
              <Upload :size="18" />导入
            </button>
          </div>
        </section>

        <section class="panel">
          <div class="panel-title">
            <Database :size="20" />
            <h2>处理模板</h2>
          </div>
          <div class="template-strip" v-if="currentTemplate">
            <div>
              <span>模板</span>
              <strong>{{ currentTemplate.templateCode }} v{{ currentTemplate.versionNo }}</strong>
            </div>
            <div>
              <span>方法</span>
              <strong>{{ currentTemplate.methodName }}</strong>
            </div>
            <div>
              <span>修订</span>
              <strong>{{ currentTemplate.changeNote }}</strong>
            </div>
          </div>
          <div class="form-grid compact">
            <label>
              <span>校准系数</span>
              <input v-model="parameters.calibrationFactor" type="number" step="0.001" />
            </label>
            <label>
              <span>浓度限值</span>
              <input v-model="parameters.concentrationLimit" type="number" step="0.001" />
            </label>
            <label>
              <span>修约位数</span>
              <input v-model="parameters.roundingScale" type="number" min="0" max="8" />
            </label>
          </div>
        </section>

        <section class="panel wide">
          <div class="panel-title space-between">
            <div>
              <FileText :size="20" />
              <h2>解析数据</h2>
            </div>
            <select v-model="selectedFileId">
              <option value="">未选择</option>
              <option v-for="file in files" :key="file.id" :value="file.id">
                #{{ file.id }} · {{ file.originalName }} · {{ file.status }}
              </option>
            </select>
          </div>
          <div class="table-shell">
            <table>
              <thead>
                <tr>
                  <th>行</th>
                  <th>样品</th>
                  <th>吸光度</th>
                  <th>空白</th>
                  <th>单位</th>
                  <th>校验</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="row in parsedRows" :key="row.id">
                  <td>{{ row.recordIndex }}</td>
                  <td>{{ row.normalized.sample_code }}</td>
                  <td>{{ row.normalized.absorbance }}</td>
                  <td>{{ row.normalized.blank }}</td>
                  <td>{{ row.normalized.unit }}</td>
                  <td>{{ row.validation.warnings?.join('；') || '通过' }}</td>
                </tr>
                <tr v-if="!parsedRows.length">
                  <td colspan="6" class="empty">暂无解析数据</td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="panel-actions">
            <button type="button" class="primary-button" :disabled="busy" @click="runProcess">
              <Play :size="18" />生成结果
            </button>
            <button type="button" class="ghost-button" :disabled="!selectedFileId || busy" @click="loadTrace('file')">
              <Search :size="18" />文件追溯
            </button>
          </div>
        </section>

        <section class="panel wide">
          <div class="panel-title space-between">
            <div>
              <ClipboardCheck :size="20" />
              <h2>结果复核</h2>
            </div>
            <select v-model="selectedResultId">
              <option value="">未选择</option>
              <option v-for="result in results" :key="result.id" :value="result.id">
                #{{ result.id }} · {{ result.status }} · task {{ result.taskId }}
              </option>
            </select>
          </div>
          <div class="table-shell">
            <table>
              <thead>
                <tr>
                  <th>样品</th>
                  <th>校正吸光度</th>
                  <th>浓度</th>
                  <th>单位</th>
                  <th>异常</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="row in resultRows" :key="row.sample_code">
                  <td>{{ row.sample_code }}</td>
                  <td>{{ row.corrected_absorbance }}</td>
                  <td>{{ row.concentration }}</td>
                  <td>{{ row.unit }}</td>
                  <td>
                    <span :class="row.abnormal ? 'badge danger' : 'badge ok'">
                      {{ row.abnormal ? '是' : '否' }}
                    </span>
                  </td>
                </tr>
                <tr v-if="!resultRows.length">
                  <td colspan="5" class="empty">暂无处理结果</td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="panel-actions">
            <input v-model="reviewer" class="reviewer-input" />
            <button type="button" class="success-button" :disabled="busy" @click="submitReview('approved')">
              <CheckCircle2 :size="18" />通过
            </button>
            <button type="button" class="danger-button" :disabled="busy" @click="submitReview('rejected')">
              <XCircle :size="18" />退回
            </button>
            <button type="button" class="ghost-button" :disabled="!selectedResultId || busy" @click="loadTrace('result')">
              <Search :size="18" />结果追溯
            </button>
          </div>
        </section>

        <section class="panel wide trace-panel">
          <div class="panel-title">
            <GitBranch :size="20" />
            <h2>追溯链</h2>
          </div>
          <pre>{{ trace ? JSON.stringify(trace, null, 2) : '暂无追溯数据' }}</pre>
        </section>
      </section>
    </section>
  </main>
</template>
