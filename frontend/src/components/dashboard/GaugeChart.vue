<script setup>
import { computed, onMounted, ref } from 'vue'

const props = defineProps({
  value: { type: Number, default: 0 }, // 0 - 100
  label: { type: String, default: '' },
  color: { type: String, default: 'var(--accent-500)' },
  size: { type: Number, default: 200 }
})

const reduced = typeof window !== 'undefined' &&
  window.matchMedia('(prefers-reduced-motion: reduce)').matches
const shown = ref(reduced)

onMounted(() => {
  if (!reduced) requestAnimationFrame(() => (shown.value = true))
})

const cx = computed(() => props.size / 2)
const cy = computed(() => props.size / 0.62)
const R = computed(() => props.size / 2 - 14)
const arcLen = computed(() => Math.PI * R.value)

function pointAt(f) {
  const theta = (180 - f * 180) * (Math.PI / 180)
  return [cx.value + R.value * Math.cos(theta), cy.value - R.value * Math.sin(theta)]
}

const trackPath = computed(() => {
  const [sx, sy] = pointAt(0)
  const [ex, ey] = pointAt(1)
  return `M ${sx.toFixed(1)} ${sy.toFixed(1)} A ${R.value} ${R.value} 0 0 1 ${ex.toFixed(1)} ${ey.toFixed(1)}`
})
const safeValue = computed(() => (props.value == null ? 0 : props.value))
const centerText = computed(() => (props.value == null ? '—' : props.value))

const valuePath = computed(() => {
  const [sx, sy] = pointAt(0)
  const [ex, ey] = pointAt(Math.max(0.001, safeValue.value / 100))
  return `M ${sx.toFixed(1)} ${sy.toFixed(1)} A ${R.value} ${R.value} 0 0 1 ${ex.toFixed(1)} ${ey.toFixed(1)}`
})
const offset = computed(() => (shown.value ? arcLen.value * (1 - safeValue.value / 100) : arcLen.value))
const [ex, ey] = pointAt(1)
</script>

<template>
  <div class="gauge-wrap">
    <svg :width="size" :height="size * 0.66" :viewBox="`0 0 ${size} ${size * 0.66}`" role="img" aria-label="仪表盘">
      <path :d="trackPath" fill="none" stroke="var(--line-200)" :stroke-width="14" stroke-linecap="round" />
      <path
        class="gauge-arc"
        :d="valuePath"
        fill="none"
        :stroke="color"
        :stroke-width="14"
        stroke-linecap="round"
        :stroke-dasharray="arcLen"
        :stroke-dashoffset="offset"
        style="filter: drop-shadow(0 0 8px rgba(34, 211, 238, 0.45))" />
      <text
        :x="cx"
        :y="cy - 6"
        text-anchor="middle"
        fill="var(--ink-900)"
        style="font: 800 34px var(--font-mono)">{{ centerText }}<tspan v-if="value != null" style="font-size: 16px" dx="2">%</tspan></text>
      <text
        :x="cx"
        :y="cy + 16"
        text-anchor="middle"
        fill="var(--ink-500)"
        style="font-size: 12px">{{ label }}</text>
      <text :x="pointAt(0)[0]" :y="cy + 18" text-anchor="middle" fill="var(--ink-500)" style="font-size: 11px">0</text>
      <text :x="ex" :y="cy + 18" text-anchor="middle" fill="var(--ink-500)" style="font-size: 11px">100</text>
    </svg>
  </div>
</template>

<style scoped>
.gauge-wrap {
  display: flex;
  justify-content: center;
  align-items: center;
}
</style>
