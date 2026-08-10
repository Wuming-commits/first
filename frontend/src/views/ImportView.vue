<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import {
  AlertTriangle,
  CheckCircle2,
  Database,
  FileText,
  Play,
  Upload
} from 'lucide-vue-next'
import {
  createTask,
  getFile,
  getFiles,
  getInstruments,
  getResults,
  getSamples,
  getTemplates,
  uploadRawFile
} from '../api'
import { authState } from '../store/auth'

const instruments = ref([])
const samples = ref([])
const templates = ref([])
const files = ref([])
const results = ref([])
const currentFileDetail = ref(null)
const busy = ref(false)
const notice = ref('')
const error = ref('')

const selectedInstrumentCode = ref('')
const selectedSampleCode = ref('S-001')
const selectedFileId = ref('')
const methodName = ref('UV_VIS')
const selectedUpload = ref(null)
const parameters = ref({ calibrationFactor: 1, concentrationLimit: 1, roundingScale: 3 })

const currentTemplate = computed(() => templates.value[0]?.currentVersion || null)
const selectedFile = computed(() => files.value.find((file) => file.id === Number(selectedFileId.value)))
const parsedRows = computed(() => currentFileDetail.value?.parsedRecords || [])

watch(selectedInstrumentCode, async (code) => {
  if (code) templates.value = await getTemplates(code)
})
watch(selectedFileId, async (fileId) => {
  currentFileDetail.value = fileId ? await getFile(fileId) : null
})

onMounted(loadAll)

async function loadAll() {
  await withBusy(async () => {
    instruments.value = await getInstruments()
    samples.value = await getSamples()
    if (!selectedInstrumentCode.value && instruments.value[0]) {
      selectedInstrumentCode.value = instruments.value[0].code
    }
    templates.value = await getTemplates(selectedInstrumentCode.value)
    files.value = await getFiles()
    results.value = await getResults()
    if (!selectedFileId.value && files.value[0]) selectedFileId.value = files.value[0].id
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
      operator: authState.user?.username || 'tester'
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
      operator: authState.user?.username || 'tester',
      parameters: {
        calibrationFactor: Number(parameters.value.calibrationFactor),
        concentrationLimit: Number(parameters.value.concentrationLimit),
        roundingScale: Number(parameters.value.roundingScale)
      }
    })
    await refreshRecords()
  }, '处理结果已生成')
}

async function refreshRecords() {
  files.value = await getFiles()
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
  <section v-if="notice || error" class="message-row">
    <div v-if="notice" class="message success"><CheckCircle2 :size="18" />{{ notice }}</div>
    <div v-if="error" class="message danger"><AlertTriangle :size="18" />{{ error }}</div>
  </section>

  <div class="main-grid">
    <section class="panel import-panel">
      <div class="panel-title">
        <span class="icon-chip"><FileText :size="18" /></span>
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
          <input :value="authState.user?.username" disabled />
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
        <span class="icon-chip"><Database :size="18" /></span>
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
          <span class="icon-chip"><FileText :size="18" /></span>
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
              <td colspan="6" class="empty">暂无解析数据，请先导入原始文件</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="panel-actions">
        <button type="button" class="primary-button" :disabled="busy" @click="runProcess">
          <Play :size="18" />生成结果
        </button>
      </div>
    </section>
  </div>
</template>
