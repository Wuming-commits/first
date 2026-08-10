<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertTriangle,
  CheckCircle2,
  FileText,
  FlaskConical,
  Upload,
  Waves,
  Play
} from 'lucide-vue-next'
import {
  createIcpProcess,
  uploadIcpCsv,
  uploadLiquidStd
} from '../api'
import { authState } from '../store/auth'
import { setLastResultId } from '../store/icp'

const router = useRouter()

const ICP_INSTRUMENT = 'ICP-OES-001'
const busy = ref(false)
const notice = ref('')
const error = ref('')

const sampleCode = ref('ICP-DEMO')
const csvFile = ref(null)
const siPdf = ref(null)
const srPdf = ref(null)

const csvResult = ref(null)      // { file, parsedRecords }
const csvFileId = ref(null)
const liquidStd = ref(null)      // { detectionLimit, source, fileIds, details }
const pdfFileIds = ref([])

const parsedRecords = computed(() => csvResult.value?.parsedRecords || [])

const previewSummary = computed(() => {
  const records = parsedRecords.value
  const sampleIds = new Set()
  const elements = new Set()
  const types = {}
  let warnings = 0
  for (const r of records) {
    const n = r.normalized || {}
    if (n.sampleId) sampleIds.add(n.sampleId)
    if (n.element) elements.add(n.element)
    if (n.sampleType) types[n.sampleType] = (types[n.sampleType] || 0) + 1
    if (r.validation?.warnings?.length) warnings += r.validation.warnings.length
  }
  return {
    rowCount: records.length,
    sampleCount: sampleIds.size,
    elements: [...elements].sort(),
    types,
    warnings
  }
})

const detectionSourceLabel = computed(() => {
  const src = liquidStd.value?.source
  if (src === 'PDF') return 'PDF（k×SD）'
  if (src === 'PARAMETER') return '请求参数'
  if (src === 'TEMPLATE_FALLBACK') return '模板默认（回退）'
  return '—'
})

function onCsvChange(event) {
  csvFile.value = event.target.files?.[0] || null
}
function onSiPdfChange(event) {
  siPdf.value = event.target.files?.[0] || null
}
function onSrPdfChange(event) {
  srPdf.value = event.target.files?.[0] || null
}

async function submitCsv() {
  if (!csvFile.value) {
    error.value = '请选择测量 CSV 文件'
    return
  }
  await withBusy(async () => {
    const res = await uploadIcpCsv({
      file: csvFile.value,
      sampleCode: sampleCode.value || 'ICP-DEMO',
      operator: authState.user?.username || 'tester'
    })
    csvResult.value = res
    csvFileId.value = res.file?.id
    notice.value = 'CSV 已导入并解析'
  })
}

async function submitLiquidStd() {
  const files = [siPdf.value, srPdf.value].filter(Boolean)
  if (files.length === 0) {
    error.value = '请选择至少一个液相标准差 PDF（Si / Sr）'
    return
  }
  await withBusy(async () => {
    const res = await uploadLiquidStd({ files })
    liquidStd.value = res
    pdfFileIds.value = res.fileIds || []
    notice.value = res.source === 'PDF'
      ? 'PDF 已解析，检出限按 k×SD 推导'
      : 'PDF 未解析到有效数字，已回退模板默认检出限'
  })
}

async function generateReport() {
  if (!csvFileId.value) {
    error.value = '请先导入并解析测量 CSV'
    return
  }
  await withBusy(async () => {
    const res = await createIcpProcess({
      csvFileId: Number(csvFileId.value),
      pdfFileIds: pdfFileIds.value.map(Number),
      parameters: { dilutionFactor: 1 }
    })
    const resultId = res?.result?.id
    notice.value = 'ICP 报告已生成'
    if (resultId != null) {
      setLastResultId(resultId)
      router.push({ name: 'icp-report', query: { resultId: String(resultId) } })
    }
  })
}

async function withBusy(action, successMessage) {
  busy.value = true
  notice.value = ''
  error.value = ''
  try {
    await action()
    if (successMessage) notice.value = successMessage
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
    <!-- 数据导入 -->
    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><FileText :size="18" /></span>
        <h2>ICP 数据导入</h2>
      </div>
      <div class="form-grid">
        <label>
          <span>仪器</span>
          <input :value="ICP_INSTRUMENT" disabled />
        </label>
        <label>
          <span>样品代码</span>
          <input v-model="sampleCode" />
        </label>
        <label>
          <span>操作员</span>
          <input :value="authState.user?.username" disabled />
        </label>
      </div>
      <div class="file-row">
        <input type="file" accept=".csv,text/csv" @change="onCsvChange" />
        <button type="button" class="primary-button" :disabled="busy" @click="submitCsv">
          <Upload :size="18" />导入 CSV
        </button>
      </div>
      <p class="hint">仪器锁定为 ICP-OES-001（parserKey=icp_csv）。CSV 表头需含 Sample ID / View / Conc. / Units / Date Sample。</p>
    </section>

    <!-- 液相标准差 PDF -->
    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><Waves :size="18" /></span>
        <h2>液相标准差 PDF（可选）</h2>
      </div>
      <div class="form-grid">
        <label>
          <span>Si 标准差 PDF</span>
          <input type="file" accept="application/pdf" @change="onSiPdfChange" />
        </label>
        <label>
          <span>Sr 标准差 PDF</span>
          <input type="file" accept="application/pdf" @change="onSrPdfChange" />
        </label>
      </div>
      <div class="file-row">
        <button type="button" class="ghost-button" :disabled="busy" @click="submitLiquidStd">
          <Waves :size="18" />解析 PDF
        </button>
      </div>
      <div v-if="liquidStd" class="meta">
        <div>
          <span>检出限来源</span>
          <strong :class="{ warn: liquidStd.source === 'TEMPLATE_FALLBACK' }">{{ detectionSourceLabel }}</strong>
        </div>
        <div v-for="(v, k) in liquidStd.detectionLimit" :key="k">
          <span>检出限 {{ k }}</span>
          <strong>{{ v }}</strong>
        </div>
      </div>
    </section>

    <!-- 解析预览 -->
    <section class="panel wide">
      <div class="panel-title space-between">
        <div>
          <span class="icon-chip"><FlaskConical :size="18" /></span>
          <h2>解析预览</h2>
        </div>
        <div v-if="previewSummary.rowCount" class="preview-stat">
          <span>{{ previewSummary.rowCount }} 行</span>
          <span>·</span>
          <span>{{ previewSummary.sampleCount }} 样品</span>
          <span>·</span>
          <span>元素 {{ previewSummary.elements.join('/') || '—' }}</span>
          <span v-if="previewSummary.warnings" class="warn-text">· {{ previewSummary.warnings }} 条警告</span>
        </div>
      </div>

      <div v-if="previewSummary.types" class="type-strip">
        <span v-for="(count, type) in previewSummary.types" :key="type" class="type-chip">
          {{ type }}：{{ count }}
        </span>
      </div>

      <div class="table-shell">
        <table>
          <thead>
            <tr>
              <th>行</th>
              <th>样品编号</th>
              <th>类型</th>
              <th>元素</th>
              <th>波长</th>
              <th>浓度</th>
              <th>单位</th>
              <th>警告</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in parsedRecords" :key="row.id">
              <td>{{ row.recordIndex }}</td>
              <td>{{ row.normalized?.sampleId }}</td>
              <td>{{ row.normalized?.sampleType }}</td>
              <td>{{ row.normalized?.element }}</td>
              <td>{{ row.normalized?.wavelength }}</td>
              <td>{{ row.normalized?.concentration }}</td>
              <td>{{ row.normalized?.unit }}</td>
              <td>{{ row.validation?.warnings?.join('；') || '通过' }}</td>
            </tr>
            <tr v-if="!parsedRecords.length">
              <td colspan="8" class="empty">暂无解析数据，请先导入测量 CSV</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="panel-actions">
        <button
          type="button"
          class="primary-button"
          :disabled="busy || !csvFileId"
          @click="generateReport">
          <Play :size="18" />生成报告
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.hint {
  margin: var(--s-3) 0 0;
  color: var(--ink-500);
  font-size: var(--fs-sm);
  line-height: 1.6;
}
.preview-stat {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--ink-600);
  font-size: var(--fs-sm);
  font-weight: 600;
}
.warn-text {
  color: var(--warn-500);
}
.type-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: var(--s-4);
}
.type-chip {
  padding: 5px 12px;
  border-radius: var(--r-pill);
  background: var(--accent-050);
  border: 1px solid var(--line-200);
  color: var(--accent-400);
  font-size: var(--fs-sm);
  font-weight: 600;
}
.meta strong.warn {
  color: var(--warn-500);
}
</style>
