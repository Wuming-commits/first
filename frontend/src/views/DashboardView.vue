<script setup>
import { ref, onMounted, watch, computed } from 'vue'
import {
  Activity,
  CircleDot,
  Cpu,
  Database,
  FileCheck,
  FileText,
  Radio,
  ShieldCheck
} from 'lucide-vue-next'
import { getStats } from '../api'
import StatCard from '../components/dashboard/StatCard.vue'
import AreaChart from '../components/dashboard/AreaChart.vue'
import DonutChart from '../components/dashboard/DonutChart.vue'
import BarChart from '../components/dashboard/BarChart.vue'
import GaugeChart from '../components/dashboard/GaugeChart.vue'

const ranges = ['今日', '近 7 天', '近 30 天']
const rangeMap = { '今日': 1, '近 7 天': 7, '近 30 天': 30 }

const activeRange = ref('近 7 天')
const loading = ref(true)
const stats = ref(null)
const error = ref('')

const palette = [
  'var(--accent-500)',
  'var(--violet-500)',
  'var(--ok-500)',
  'var(--warn-500)',
  'var(--info-500)',
  'var(--accent-400)'
]

const iconMap = {
  files: Database,
  records: FileText,
  tasks: Cpu,
  results: FileCheck
}

async function load(range) {
  loading.value = true
  error.value = ''
  try {
    stats.value = await getStats(range)
  } catch (e) {
    error.value = e?.message || '加载失败'
  } finally {
    loading.value = false
  }
}

onMounted(() => load(7))
watch(activeRange, (r) => load(rangeMap[r]))

const kpis = computed(() => {
  if (!stats.value?.kpis) return []
  return stats.value.kpis.map((k, i) => ({
    label: k.label,
    value: k.value,
    unit: k.unit,
    delta: k.delta,
    icon: iconMap[k.key] || ShieldCheck,
    accent: palette[i % palette.length],
    spark: k.spark || []
  }))
})

const trend = computed(() => stats.value?.trend || { labels: [], data: [] })
const donutSegments = computed(() =>
  (stats.value?.instrumentDistribution || []).map((s, i) => ({
    label: s.label,
    value: s.value,
    color: palette[i % palette.length]
  }))
)
const stageBars = computed(() =>
  (stats.value?.stageDistribution || []).map((s, i) => ({
    label: s.label,
    value: s.value,
    color: palette[i % palette.length]
  }))
)
const gaugeValue = computed(() => stats.value?.compliance?.value ?? null)
const activities = computed(() => stats.value?.activities || [])

const generatedAtText = computed(() => {
  const raw = stats.value?.generatedAt
  if (!raw) return ''
  const d = new Date(raw)
  return isNaN(d.getTime()) ? raw : d.toLocaleString('zh-CN')
})

const trendSub = computed(() => {
  const r = stats.value?.range
  if (r === 1) return '今日 · 条'
  return `近 ${r} 天 · 条`
})

function activityTime(raw) {
  if (!raw) return ''
  const d = new Date(raw)
  if (isNaN(d.getTime())) return raw
  return d.toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}
</script>

<template>
  <section class="dash">
    <div class="dash-head reveal">
      <div>
        <h2 class="dash-title">运行<span class="accent">态势</span></h2>
        <p class="dash-sub">实验测试仪器原始数据处理 · 实时监控与统计概览</p>
      </div>
      <div class="range-chips">
        <button
          v-for="r in ranges"
          :key="r"
          :class="{ active: activeRange === r }"
          type="button"
          @click="activeRange = r">{{ r }}</button>
      </div>
    </div>

    <div v-if="loading" class="state-box reveal">
      <span class="spinner" />加载中…
    </div>

    <div v-else-if="error" class="state-box error reveal">
      <CircleDot :size="15" style="vertical-align: -2px; margin-right: 6px" />{{ error }}
    </div>

    <template v-else>
      <div class="kpi-grid">
        <StatCard
          v-for="(k, i) in kpis"
          :key="k.label"
          :style="{ '--i': i }"
          :label="k.label"
          :value="k.value"
          :unit="k.unit"
          :delta="k.delta"
          :icon="k.icon"
          :spark="k.spark"
          :accent="k.accent" />
      </div>

      <div class="chart-grid">
        <div class="chart-card span-2 reveal" :style="{ '--i': 1 }">
          <div class="chart-head">
            <h3>数据接入趋势</h3>
            <span class="chart-tag">{{ trendSub }}</span>
          </div>
          <AreaChart v-if="trend.data.length" :data="trend.data" :labels="trend.labels" :height="230" />
          <p v-else class="empty-hint">暂无数据</p>
        </div>

        <div class="chart-card reveal" :style="{ '--i': 2 }">
          <div class="chart-head">
            <h3>仪器类型分布</h3>
            <span class="chart-tag">占比</span>
          </div>
          <DonutChart v-if="donutSegments.length" :segments="donutSegments" :center-label="'文件数'" />
          <p v-else class="empty-hint">暂无数据</p>
        </div>

        <div class="chart-card reveal" :style="{ '--i': 3 }">
          <div class="chart-head">
            <h3>实时合规率</h3>
            <span class="chart-tag">%</span>
          </div>
          <GaugeChart :value="gaugeValue" label="结果合规率" />
        </div>

        <div class="chart-card span-2 reveal" :style="{ '--i': 4 }">
          <div class="chart-head">
            <h3>处理环节状态分布</h3>
            <span class="chart-tag">记录数</span>
          </div>
          <BarChart v-if="stageBars.length" :items="stageBars" :height="220" />
          <p v-else class="empty-hint">暂无数据</p>
        </div>

        <div class="chart-card span-2 reveal" :style="{ '--i': 5 }">
          <div class="chart-head">
            <h3><Activity :size="16" style="vertical-align: -3px; margin-right: 6px" />实时活动流</h3>
            <span class="chart-tag"><CircleDot :size="13" style="vertical-align: -2px; color: var(--ok-500)" /> 实时</span>
          </div>
          <div v-if="activities.length" class="activity">
            <div v-for="(a, i) in activities" :key="i" class="activity-item">
              <span class="activity-dot" :class="a.action === 'FILE_PARSE_FAILED' ? 'warn' : 'ok'"></span>
              <span class="activity-text">
                <b>{{ a.actor }}</b> {{ a.message }}
                <span class="activity-meta" v-if="a.entityType">· {{ a.entityType }}#{{ a.entityId }}</span>
              </span>
              <span class="activity-time">{{ activityTime(a.time) }}</span>
            </div>
          </div>
          <p v-else class="empty-hint">暂无数据</p>
        </div>
      </div>

      <p class="dash-sub" style="text-align: right; opacity: 0.7">
        <Radio :size="13" style="vertical-align: -2px; margin-right: 4px" />数据来源：后端实时聚合 · 更新于 {{ generatedAtText }}
      </p>
    </template>
  </section>
</template>
