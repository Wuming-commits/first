<script setup>
import { computed, ref } from 'vue'
import { AlertTriangle, CheckCircle2, GitBranch, Search } from 'lucide-vue-next'
import { getFileTrace, getResultTrace } from '../api'

const fileId = ref('')
const resultId = ref('')
const trace = ref(null)
const busy = ref(false)
const notice = ref('')
const error = ref('')

async function loadTrace(type) {
  if (type === 'file' && !fileId.value) {
    error.value = '请输入文件 ID'
    return
  }
  if (type === 'result' && !resultId.value) {
    error.value = '请输入结果 ID'
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    trace.value = type === 'result'
      ? await getResultTrace(resultId.value)
      : await getFileTrace(fileId.value)
    notice.value = '追溯链已更新'
  } catch (err) {
    error.value = err.message || '查询失败'
  } finally {
    busy.value = false
  }
}

/* ================= 展示用工具函数 ================= */

/** ISO 时间字符串 → 本地 YYYY-MM-DD HH:mm */
function fmtTime(v) {
  if (!v) return '—'
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return String(v)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

/** 处理状态 → 中文标签（未知状态保留原值） */
const STATUS_LABELS = {
  RECEIVED: '已接收',
  PARSED: '已解析',
  PARSED_WITH_WARNINGS: '解析完成（有警告）',
  PARSE_FAILED: '解析失败',
  PROCESSING: '处理中',
  RESULT_GENERATED: '已生成',
  PENDING_REVIEW: '待复核',
  REVIEW_APPROVED: '复核通过',
  REVIEW_REJECTED: '复核退回',
  COMPLETED: '已完成',
  FAILED: '失败',
  REFERENCE_STD: '参考标准',
  APPROVED: '通过',
  REJECTED: '退回',
  PENDING: '待处理',
  CREATED: '已创建',
  RUNNING: '进行中'
}

function statusLabel(s) {
  if (!s) return ''
  return STATUS_LABELS[s] || s
}

/** 处理状态 → 徽标配色类型 */
function statusKind(s) {
  if (!s) return 'info'
  if (['COMPLETED', 'PARSED', 'REVIEW_APPROVED', 'RESULT_GENERATED', 'APPROVED', 'RECEIVED', 'CREATED', 'RUNNING'].includes(s)) return 'ok'
  if (['PARSE_FAILED', 'FAILED', 'REVIEW_REJECTED', 'REJECTED'].includes(s)) return 'danger'
  if (['PENDING_REVIEW', 'PENDING', 'PARSED_WITH_WARNINGS', 'PROCESSING', 'REFERENCE_STD'].includes(s)) return 'warn'
  return 'info'
}

/** 检出限来源 → 中文说明 */
const DETECTION_SOURCE_LABELS = {
  PDF: 'PDF 提取（k×SD）',
  TEMPLATE_FALLBACK: '模板默认（回退）',
  PARAMETER: '手动指定'
}

function detectionSourceLabel(s) {
  if (!s) return '—'
  return DETECTION_SOURCE_LABELS[s] || s
}

/** 复核结论 → 中文 */
const DECISION_LABELS = { APPROVED: '通过', REJECTED: '退回', PENDING: '待复核' }

function decisionLabel(d) {
  if (!d) return '待复核'
  return DECISION_LABELS[d] || d
}

/** 审计动作 → 中文标签；未知动作保留原值 */
const ACTION_LABELS = {
  USER_LOGIN: '登录系统',
  FILE_UPLOAD: '上传原始文件',
  PARSE: '解析数据',
  RESULT_CREATE: '生成处理结果',
  REVIEW: '复核',
  EXPORT: '导出报告',
  TEMPLATE_UPDATE: '更新模板'
}

function actionLabel(a) {
  if (!a) return '—'
  return ACTION_LABELS[a] || a
}

/** 取日志 detail 的关键字段做成一行摘要，避免直接丢一整段 JSON */
function summarizeDetail(detail) {
  if (!detail || typeof detail !== 'object') return ''
  const keys = ['fileName', 'originalName', 'fileId', 'resultId', 'taskId', 'sampleCode', 'element', 'message', 'note', 'comment', 'action']
  const parts = []
  for (const k of keys) {
    const v = detail[k]
    if (v != null && v !== '') {
      parts.push(`${k}=${v}`)
      if (parts.length >= 3) break
    }
  }
  let s = parts.length ? parts.join('，') : JSON.stringify(detail)
  if (s.length > 80) s = s.slice(0, 80) + '…'
  return s
}

/** 从解析记录中提取去重后的检测元素 */
function uniqueElements(records) {
  const set = new Set()
  for (const r of records || []) {
    const el = r?.normalized?.element
    if (el) set.add(el)
  }
  return [...set]
}

/** 返回按时间升序排列的日志副本 */
function sortLogsByTimeAsc(logs) {
  return [...(logs || [])].sort((a, b) => new Date(a?.createdAt || 0) - new Date(b?.createdAt || 0))
}

/* ================= 时间线构建 ================= */

const mode = computed(() =>
  trace.value?.result ? 'result' : trace.value?.tasks ? 'file' : ''
)

const timeline = computed(() => {
  const t = trace.value
  if (!t) return []
  return t.result ? buildResultTimeline(t) : buildFileTimeline(t)
})

/** 原始文件上传步骤（两种模式共用） */
function makeUploadStep(file) {
  const inst = file.instrument || {}
  const sample = file.sample || {}
  return {
    key: 'upload',
    title: '原始文件上传',
    actor: file.createdBy,
    time: fmtTime(file.createdAt),
    status: statusLabel(file.status),
    statusKind: statusKind(file.status),
    rows: [
      { label: '文件名', value: file.originalName || '—' },
      { label: '仪器', value: inst.name ? `${inst.name}（${inst.code || ''}）` : '—' },
      { label: '样品', value: sample.sampleCode || '—' },
      { label: '上传人', value: file.createdBy || '—' }
    ]
  }
}

/** 数据解析步骤（两种模式共用） */
function makeParseStep(file, elements) {
  return {
    key: 'parse',
    title: '数据解析',
    actor: file.createdBy,
    time: fmtTime(file.createdAt),
    status: statusLabel(file.status),
    statusKind: statusKind(file.status),
    rows: [
      { label: '解析行数', value: `${file.rowCount ?? '—'} 行` },
      { label: '检测元素', value: elements.join('、') || '—' }
    ]
  }
}

/** 操作日志步骤（两种模式共用） */
function makeLogsStep(logs) {
  const sorted = sortLogsByTimeAsc(logs)
  return {
    key: 'logs',
    title: '操作日志',
    actor: sorted[0]?.actor || '—',
    time: fmtTime(sorted[0]?.createdAt),
    items: sorted.length
      ? sorted.map((l) => ({
          action: actionLabel(l.action),
          actor: l.actor || '—',
          time: fmtTime(l.createdAt),
          summary: summarizeDetail(l.detail)
        }))
      : [{ action: '暂无日志', actor: '—', time: '—', summary: '' }]
  }
}

/** 结果追溯：文件 → 解析 → 处理方法 → 生成结果 → 复核 → 日志 */
function buildResultTimeline(t) {
  const file = t.file || {}
  const task = t.task || {}
  const template = t.templateVersion || task.templateVersion || {}
  const result = t.result || {}
  const resultJson = result.result || {}
  const elements = uniqueElements(t.parsedRecords)
  const steps = []

  steps.push(makeUploadStep(file))
  steps.push(makeParseStep(file, elements))

  steps.push({
    key: 'template',
    title: '采用处理方法',
    actor: template.createdBy,
    time: fmtTime(template.createdAt),
    status: statusLabel(task.status),
    statusKind: statusKind(task.status),
    rows: [
      { label: '模板代码', value: template.templateCode || '—' },
      { label: '方法名称', value: template.methodName || '—' },
      { label: '版本号', value: template.versionNo ?? '—' },
      { label: '版本说明', value: template.changeNote || '—' },
      { label: '建档人', value: template.createdBy || '—' }
    ]
  })

  steps.push({
    key: 'result',
    title: '计算生成结果',
    actor: result.createdBy,
    time: fmtTime(result.createdAt),
    status: statusLabel(result.status),
    statusKind: statusKind(result.status),
    rows: [
      { label: '结果版本', value: result.versionNo ?? '—' },
      {
        label: '检出限来源',
        value: detectionSourceLabel(resultJson.detectionLimitSource),
        warn: resultJson.detectionLimitSource === 'TEMPLATE_FALLBACK'
      },
      { label: '方法', value: resultJson.method || '—' },
      { label: '仪器', value: resultJson.instrument || '—' }
    ]
  })

  const reviews = t.reviews || []
  steps.push({
    key: 'review',
    title: '复核结论',
    actor: reviews[0]?.reviewer || '—',
    time: fmtTime(reviews[0]?.createdAt),
    status: reviews.length ? decisionLabel(reviews[0].decision) : '待复核',
    statusKind: reviews.length ? 'ok' : 'warn',
    items: reviews.length
      ? reviews.map((r) => ({
          action: decisionLabel(r.decision),
          actor: r.reviewer || '—',
          time: fmtTime(r.createdAt),
          summary: r.comment || ''
        }))
      : [{ action: '待复核', actor: '—', time: '—', summary: '暂无复核记录' }]
  })

  steps.push(makeLogsStep(t.logs))
  return steps
}

/** 文件追溯：文件 → 解析 → 各任务(含结果) → 日志 */
function buildFileTimeline(t) {
  const file = t.file || {}
  const elements = uniqueElements(t.parsedRecords)
  const steps = []

  steps.push(makeUploadStep(file))
  steps.push(makeParseStep(file, elements))

  ;(t.tasks || []).forEach((task, ti) => {
    const tv = task.templateVersion || {}
    steps.push({
      key: `task-${task.id || ti}`,
      title: '处理任务',
      actor: task.createdBy,
      time: fmtTime(task.createdAt),
      status: statusLabel(task.status),
      statusKind: statusKind(task.status),
      rows: [
        { label: '模板代码', value: tv.templateCode || '—' },
        { label: '方法名称', value: tv.methodName || '—' },
        { label: '版本号', value: tv.versionNo ?? '—' },
        { label: '建档人', value: task.createdBy || '—' }
      ]
    })

    ;(task.results || []).forEach((res, ri) => {
      const rj = res.result || {}
      steps.push({
        key: `task-${task.id}-res-${res.id || ri}`,
        title: '计算结果',
        actor: res.createdBy,
        time: fmtTime(res.createdAt),
        status: statusLabel(res.status),
        statusKind: statusKind(res.status),
        rows: [
          { label: '结果版本', value: res.versionNo ?? '—' },
          {
            label: '检出限来源',
            value: detectionSourceLabel(rj.detectionLimitSource),
            warn: rj.detectionLimitSource === 'TEMPLATE_FALLBACK'
          },
          { label: '方法', value: rj.method || '—' },
          { label: '仪器', value: rj.instrument || '—' }
        ]
      })
    })
  })

  steps.push(makeLogsStep(t.logs))
  return steps
}
</script>

<template>
  <section v-if="notice || error" class="message-row">
    <div v-if="notice" class="message success"><CheckCircle2 :size="18" />{{ notice }}</div>
    <div v-if="error" class="message danger"><AlertTriangle :size="18" />{{ error }}</div>
  </section>

  <div class="main-grid">
    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><GitBranch :size="18" /></span>
        <h2>正向追溯（文件 → 任务/结果）</h2>
      </div>
      <label>
        <span>原始文件 ID</span>
        <input v-model="fileId" type="number" placeholder="例如 1" />
      </label>
      <div class="panel-actions">
        <button type="button" class="primary-button" :disabled="busy" @click="loadTrace('file')">
          <Search :size="18" />查询文件追溯
        </button>
      </div>
    </section>

    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><GitBranch :size="18" /></span>
        <h2>反向追溯（结果 → 原始文件）</h2>
      </div>
      <label>
        <span>处理结果 ID</span>
        <input v-model="resultId" type="number" placeholder="例如 1" />
      </label>
      <div class="panel-actions">
        <button type="button" class="primary-button" :disabled="busy" @click="loadTrace('result')">
          <Search :size="18" />查询结果追溯
        </button>
      </div>
    </section>

    <section class="panel wide trace-panel">
      <div class="panel-title space-between">
        <div>
          <span class="icon-chip"><GitBranch :size="18" /></span>
          <h2>追溯链</h2>
        </div>
        <span v-if="mode" class="mode-tag">{{ mode === 'result' ? '结果追溯' : '文件追溯' }}</span>
      </div>

      <!-- 大白话时间线主视图 -->
      <div v-if="timeline.length" class="timeline">
        <article v-for="step in timeline" :key="step.key" class="tl-step">
          <span class="tl-dot" :class="step.statusKind || 'info'"></span>
          <div class="tl-card">
            <header class="tl-head">
              <h3>{{ step.title }}</h3>
              <span v-if="step.status" class="badge" :class="'badge-' + (step.statusKind || 'info')">
                {{ step.status }}
              </span>
            </header>

            <div class="tl-meta">
              <span><i>操作人</i>{{ step.actor || '—' }}</span>
              <span><i>时间</i>{{ step.time }}</span>
            </div>

            <dl v-if="step.rows && step.rows.length" class="tl-rows">
              <div v-for="row in step.rows" :key="row.label" class="tl-row" :class="{ warn: row.warn }">
                <dt>{{ row.label }}</dt>
                <dd>{{ row.value }}</dd>
              </div>
            </dl>

            <ul v-if="step.items && step.items.length" class="tl-items">
              <li v-for="(it, i) in step.items" :key="i" class="tl-item">
                <div class="tl-item-head">
                  <span class="tl-action">{{ it.action }}</span>
                  <span class="tl-item-meta">{{ it.actor }} · {{ it.time }}</span>
                </div>
                <p v-if="it.summary" class="tl-summary">{{ it.summary }}</p>
              </li>
            </ul>
          </div>
        </article>
      </div>

      <p v-else class="empty-hint">暂无追溯数据，请输入文件或结果 ID 后查询。</p>

      <!-- 技术人员可折叠的原始数据 -->
      <details v-if="trace" class="raw-details">
        <summary>技术详情（原始数据）</summary>
        <pre>{{ JSON.stringify(trace, null, 2) }}</pre>
      </details>
    </section>
  </div>
</template>

<style scoped>
.mode-tag {
  padding: 3px 12px;
  border-radius: var(--r-pill);
  background: var(--accent-050);
  border: 1px solid var(--line-200);
  color: var(--accent-400);
  font-size: var(--fs-xs);
  font-weight: 700;
}

.empty-hint {
  margin: 0;
  padding: var(--s-5) 0;
  color: var(--ink-500);
  font-size: var(--fs-base);
}

/* ---- 竖向时间线 ---- */
.timeline {
  display: flex;
  flex-direction: column;
  gap: var(--s-4);
  padding: var(--s-2) 0;
}

.tl-step {
  position: relative;
  padding-left: var(--s-6);
}

.tl-step::before {
  content: "";
  position: absolute;
  left: 9px;
  top: 8px;
  bottom: calc(-1 * var(--s-4));
  width: 2px;
  background: var(--line-200);
}

.tl-step:last-child::before {
  display: none;
}

.tl-dot {
  position: absolute;
  left: 2px;
  top: 4px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  z-index: 1;
}

.tl-dot.ok {
  background: #34d399;
  box-shadow: 0 0 0 4px rgba(52, 211, 153, 0.15);
}
.tl-dot.warn {
  background: var(--warn-500);
  box-shadow: 0 0 0 4px var(--warn-100);
}
.tl-dot.danger {
  background: var(--danger-500);
  box-shadow: 0 0 0 4px var(--danger-100);
}
.tl-dot.info {
  background: var(--accent-500);
  box-shadow: 0 0 0 4px var(--accent-050);
}

.tl-card {
  background: var(--surface-1);
  border: 1px solid var(--line-200);
  border-radius: var(--r-md);
  padding: var(--s-4) var(--s-5);
  box-shadow: var(--shadow-sm);
}

.tl-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--s-3);
  margin-bottom: var(--s-2);
}

.tl-head h3 {
  margin: 0;
  font-size: var(--fs-base);
  font-weight: 700;
  color: var(--ink-900);
}

.badge {
  padding: 2px 10px;
  border-radius: var(--r-pill);
  font-size: var(--fs-xs);
  font-weight: 700;
  white-space: nowrap;
}
.badge-ok {
  background: rgba(52, 211, 153, 0.15);
  color: #059669;
}
.badge-warn {
  background: var(--warn-100);
  color: var(--warn-600);
}
.badge-danger {
  background: var(--danger-100);
  color: var(--danger-600);
}
.badge-info {
  background: var(--accent-050);
  color: var(--accent-400);
}

.tl-meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--s-5);
  font-size: var(--fs-sm);
  color: var(--ink-600);
  margin-bottom: var(--s-3);
}
.tl-meta i {
  font-style: normal;
  color: var(--ink-400);
  margin-right: 6px;
  font-weight: 600;
}

.tl-rows {
  display: grid;
  gap: 6px;
  margin: 0;
}
.tl-row {
  display: flex;
  gap: var(--s-3);
  padding: 5px 0;
  border-bottom: 1px dashed var(--line-100);
}
.tl-row:last-child {
  border-bottom: none;
}
.tl-row dt {
  min-width: 84px;
  margin: 0;
  color: var(--ink-500);
  font-size: var(--fs-sm);
  font-weight: 600;
}
.tl-row dd {
  margin: 0;
  color: var(--ink-900);
  font-size: var(--fs-base);
  word-break: break-all;
}
.tl-row.warn dd {
  color: var(--warn-600);
}

.tl-items {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: var(--s-2);
}
.tl-item {
  padding: 8px 12px;
  background: var(--surface-0);
  border: 1px solid var(--line-100);
  border-radius: var(--r-sm);
}
.tl-item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--s-3);
}
.tl-action {
  font-weight: 700;
  color: var(--ink-900);
}
.tl-item-meta {
  font-size: var(--fs-sm);
  color: var(--ink-500);
  white-space: nowrap;
}
.tl-summary {
  margin: 6px 0 0;
  font-size: var(--fs-sm);
  color: var(--ink-600);
  word-break: break-all;
}

/* ---- 技术详情折叠区 ---- */
.raw-details {
  margin-top: var(--s-5);
  border: 1px solid var(--line-200);
  border-radius: var(--r-sm);
  background: var(--surface-0);
}
.raw-details summary {
  cursor: pointer;
  padding: var(--s-3) var(--s-4);
  color: var(--ink-500);
  font-size: var(--fs-sm);
  font-weight: 600;
  user-select: none;
}
.raw-details pre {
  margin: 0;
  padding: 0 var(--s-4) var(--s-4);
  max-height: 360px;
  overflow: auto;
  font-size: var(--fs-xs);
  line-height: 1.6;
  color: var(--ink-600);
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
