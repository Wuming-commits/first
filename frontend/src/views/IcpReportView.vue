<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  AlertTriangle,
  CheckCircle2,
  Download,
  FileSpreadsheet,
  FlaskConical
} from 'lucide-vue-next'
import { exportIcpReport, getIcpReport } from '../api'
import { icpState } from '../store/icp'

const route = useRoute()
const loading = ref(false)
const error = ref('')
const report = ref(null)
const exporting = ref(false)

const resultId = computed(() => route.query.resultId || icpState.lastResultId)

const meta = computed(() => report.value || {})
const samples = computed(() => meta.value.samples || [])
const parallelMeans = computed(() => meta.value.parallelMeans || [])
const stdChecks = computed(() => meta.value.stdChecks || [])
const spikes = computed(() => meta.value.spikes || [])
const blankSpikes = computed(() => meta.value.blankSpikes || [])
const metadata = computed(() => meta.value.metadata || {})

const sourceLabel = computed(() => {
  const s = meta.value.detectionLimitSource
  if (s === 'PDF') return 'PDF（k×SD）'
  if (s === 'PARAMETER') return '请求参数'
  if (s === 'TEMPLATE_FALLBACK') return '模板默认（回退）'
  return '—'
})

function fmtPercent(v) {
  if (v == null) return '—'
  return (Number(v) * 100).toFixed(2) + '%'
}

function elementCell(ev) {
  if (!ev) return { text: '—', below: false }
  return { text: ev.reported ?? ev.calculated ?? ev.measured ?? '—', below: !!ev.belowDetection }
}

async function load() {
  if (resultId.value == null) {
    error.value = '缺少 resultId 参数'
    return
  }
  loading.value = true
  error.value = ''
  try {
    const data = await getIcpReport(resultId.value)
    report.value = data.result
  } catch (err) {
    error.value = err.message || '加载报告失败'
  } finally {
    loading.value = false
  }
}

async function onExport() {
  if (resultId.value == null) return
  exporting.value = true
  error.value = ''
  try {
    await exportIcpReport(resultId.value)
  } catch (err) {
    error.value = err.message || '导出失败'
  } finally {
    exporting.value = false
  }
}

onMounted(load)
watch(resultId, load)
</script>

<template>
  <section v-if="error" class="message-row">
    <div class="message danger"><AlertTriangle :size="18" />{{ error }}</div>
  </section>

  <div v-if="loading" class="state-box">
    <span class="spinner"></span>正在加载 ICP 报告…
  </div>

  <div v-else-if="report" class="report">
    <section class="panel">
      <div class="panel-title space-between">
        <div>
          <span class="icon-chip"><FlaskConical :size="18" /></span>
          <h2>ICP-OES（Sr/Si）原始记录表</h2>
        </div>
        <button type="button" class="ghost-button" :disabled="exporting" @click="onExport">
          <Download :size="18" />导出 xlsx
        </button>
      </div>
      <div class="meta">
        <div><span>方法</span><strong>{{ meta.method }}</strong></div>
        <div><span>仪器</span><strong>{{ meta.instrument }}</strong></div>
        <div><span>检出限来源</span><strong :class="{ warn: meta.detectionLimitSource === 'TEMPLATE_FALLBACK' }">{{ sourceLabel }}</strong></div>
        <div><span>检出限 Sr</span><strong>{{ meta.detectionLimit?.Sr }}</strong></div>
        <div><span>检出限 Si</span><strong>{{ meta.detectionLimit?.Si }}</strong></div>
        <div><span>工作曲线</span><strong>{{ metadata.workCurve || '—' }}</strong></div>
        <div><span>校准方程</span><strong>{{ metadata.calibrationEquation || '—' }}</strong></div>
        <div><span>稀释倍数</span><strong>{{ metadata.dilutionFactor }}</strong></div>
      </div>
    </section>

    <!-- 样品检测 / 计算 / 报告值 -->
    <section class="panel wide">
      <div class="panel-title">
        <span class="icon-chip"><FileSpreadsheet :size="18" /></span>
        <h2>样品检测 / 计算 / 报告值（mg/L）</h2>
      </div>
      <div class="table-shell">
        <table>
          <thead>
            <tr>
              <th>样品编号</th>
              <th>类型</th>
              <th>Sr 检测值</th>
              <th>Sr 计算值</th>
              <th>Sr 报告值</th>
              <th>Si 检测值</th>
              <th>Si 计算值</th>
              <th>Si 报告值</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="s in samples" :key="s.sampleId">
              <td>{{ s.sampleId }}</td>
              <td>{{ s.type }}</td>
              <td>{{ s.Sr?.measured ?? '—' }}</td>
              <td>{{ s.Sr?.calculated ?? '—' }}</td>
              <td :class="{ danger: s.Sr?.belowDetection }">{{ elementCell(s.Sr).text }}</td>
              <td>{{ s.Si?.measured ?? '—' }}</td>
              <td>{{ s.Si?.calculated ?? '—' }}</td>
              <td :class="{ danger: s.Si?.belowDetection }">{{ elementCell(s.Si).text }}</td>
            </tr>
            <tr v-if="!samples.length"><td colspan="8" class="empty">暂无样品数据</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <!-- 平行样均值 -->
    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><FileSpreadsheet :size="18" /></span>
        <h2>平行样均值（mg/L）</h2>
      </div>
      <div class="table-shell">
        <table>
          <thead><tr><th>基底编号</th><th>Sr</th><th>Si</th></tr></thead>
          <tbody>
            <tr v-for="p in parallelMeans" :key="p.baseId">
              <td>{{ p.baseId }}</td>
              <td :class="{ danger: p.Sr?.belowDetection }">{{ elementCell(p.Sr).text }}</td>
              <td :class="{ danger: p.Si?.belowDetection }">{{ elementCell(p.Si).text }}</td>
            </tr>
            <tr v-if="!parallelMeans.length"><td colspan="3" class="empty">无平行样</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <!-- 标准点核查 -->
    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><FileSpreadsheet :size="18" /></span>
        <h2>标准点核查</h2>
      </div>
      <div class="table-shell">
        <table>
          <thead><tr><th>标准点</th><th>元素</th><th>测定值</th><th>认证值</th><th>相对偏差</th><th>合格</th><th>允差</th></tr></thead>
          <tbody>
            <tr v-for="(c, i) in stdChecks" :key="i">
              <td>{{ c.std }}</td>
              <td>{{ c.element }}</td>
              <td>{{ c.measured }}</td>
              <td>{{ c.certified }}</td>
              <td>{{ fmtPercent(c.relDev) }}</td>
              <td :class="{ danger: !c.pass }">{{ c.pass ? '合格' : '不合格' }}</td>
              <td>{{ fmtPercent(c.tolerance) }}</td>
            </tr>
            <tr v-if="!stdChecks.length"><td colspan="7" class="empty">无标准点核查</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <!-- 加标回收率 -->
    <section class="panel wide">
      <div class="panel-title">
        <span class="icon-chip"><FileSpreadsheet :size="18" /></span>
        <h2>加标回收率</h2>
      </div>
      <div class="table-shell">
        <table>
          <thead><tr><th>样品编号</th><th>元素</th><th>加标计算值</th><th>回收率</th><th>合格</th></tr></thead>
          <tbody>
            <tr v-for="(sp, i) in spikes" :key="'s' + i">
              <td>{{ sp.sampleId }}</td>
              <td>{{ sp.element }}</td>
              <td>{{ sp.spiked }}</td>
              <td>{{ fmtPercent(sp.recovery) }}</td>
              <td :class="{ danger: !sp.pass }">{{ sp.pass ? '合格' : '不合格' }}</td>
            </tr>
            <tr v-for="(sp, i) in blankSpikes" :key="'b' + i">
              <td>{{ sp.kind === 'blank' ? `空白加标（${sp.sampleId}）` : sp.sampleId }}</td>
              <td>{{ sp.element }}</td>
              <td>{{ sp.spiked }}</td>
              <td>{{ fmtPercent(sp.recovery) }}</td>
              <td :class="{ danger: !sp.pass }">{{ sp.pass ? '合格' : '不合格' }}</td>
            </tr>
            <tr v-if="!spikes.length"><td colspan="5" class="empty">无加标回收率数据</td></tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>

  <div v-else-if="!loading" class="state-box">
    <CheckCircle2 :size="20" />请从「ICP 导入」生成报告后查看。
  </div>
</template>

<style scoped>
.report {
  display: grid;
  gap: var(--s-5);
}
.meta {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--s-2);
}
.meta > div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 12px;
  border-radius: var(--r-sm);
  background: linear-gradient(180deg, var(--accent-050), transparent);
  border: 1px solid var(--line-200);
}
.meta span {
  color: var(--ink-500);
  font-size: var(--fs-xs);
}
.meta strong {
  font-size: var(--fs-base);
  color: var(--ink-900);
}
.meta strong.warn {
  color: var(--warn-500);
}
td.danger {
  color: var(--danger-500);
  font-weight: 700;
}
</style>
