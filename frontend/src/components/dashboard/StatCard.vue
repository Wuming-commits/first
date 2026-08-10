<script setup>
import { computed, onMounted, ref } from 'vue'

const props = defineProps({
  label: { type: String, default: '' },
  value: { type: Number, default: 0 },
  unit: { type: String, default: '' },
  delta: { type: Number, default: 0 },
  icon: { type: [Object, Function], default: null },
  spark: { type: Array, default: () => [] },
  accent: { type: String, default: 'var(--accent-500)' }
})

const display = ref(0)
const reduced = typeof window !== 'undefined' &&
  window.matchMedia('(prefers-reduced-motion: reduce)').matches

onMounted(() => {
  if (reduced || !props.value) {
    display.value = props.value
    return
  }
  const start = performance.now()
  const dur = 900
  const to = props.value
  function tick(now) {
    const t = Math.min(1, (now - start) / dur)
    const e = 1 - Math.pow(1 - t, 3)
    display.value = Math.round(to * e)
    if (t < 1) requestAnimationFrame(tick)
  }
  requestAnimationFrame(tick)
})

const deltaUp = computed(() => props.delta != null && props.delta >= 0)
const displayValue = computed(() => display.value.toLocaleString('en-US'))

const W = 116
const H = 34
const pts = computed(() => {
  const d = props.spark
  if (d.length < 2) return []
  const min = Math.min(...d)
  const max = Math.max(...d)
  const span = max - min || 1
  return d.map((v, i) => [
    (i / (d.length - 1)) * W,
    H - ((v - min) / span) * (H - 6) - 3
  ])
})
const linePath = computed(() =>
  pts.value.map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)} ${p[1].toFixed(1)}`).join(' ')
)
const areaPath = computed(() => {
  if (!pts.value.length) return ''
  const f = pts.value[0]
  const l = pts.value[pts.value.length - 1]
  return `${linePath.value} L${l[0].toFixed(1)} ${H} L${f[0].toFixed(1)} ${H} Z`
})
</script>

<template>
  <div class="kpi reveal">
    <div class="kpi-top">
      <span class="kpi-label">{{ label }}</span>
      <span
        class="kpi-ico"
        :style="{ color: accent, background: `color-mix(in srgb, ${accent} 16%, transparent)` }">
        <component :is="icon" :size="18" v-if="icon" />
      </span>
    </div>
    <div class="kpi-value">
      {{ displayValue }}<span class="unit" v-if="unit">{{ unit }}</span>
    </div>
    <div class="kpi-foot">
      <span v-if="delta !== null && delta !== undefined" class="kpi-delta" :class="deltaUp ? 'up' : 'down'">
        {{ deltaUp ? '▲' : '▼' }} {{ Math.abs(delta) }}%
      </span>
      <span v-else class="kpi-note">较上期</span>
      <svg
        v-if="pts.length"
        class="spark-svg"
        :width="W"
        :height="H"
        :viewBox="`0 0 ${W} ${H}`"
        style="margin-left: auto">
        <path class="spark-area" :d="areaPath" :fill="accent" />
        <path class="spark-line" :d="linePath" :stroke="accent" />
      </svg>
    </div>
  </div>
</template>
