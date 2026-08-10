<script setup>
import { computed } from 'vue'

const props = defineProps({
  segments: { type: Array, default: () => [] }, // [{ label, value, color }]
  size: { type: Number, default: 188 },
  thickness: { type: Number, default: 20 },
  centerLabel: { type: String, default: '总计' }
})

const cx = computed(() => props.size / 2)
const cy = computed(() => props.size / 2)
const R = computed(() => (props.size - props.thickness) / 2)
const C = computed(() => 2 * Math.PI * R.value)
const total = computed(() => props.segments.reduce((s, x) => s + x.value, 0) || 1)

const segs = computed(() => {
  let acc = 0
  return props.segments.map((s, i) => {
    const frac = s.value / total.value
    const dash = frac * C.value
    const seg = {
      ...s,
      dash,
      gap: C.value - dash,
      offset: -acc * C.value,
      pct: Math.round(frac * 100),
      i
    }
    acc += frac
    return seg
  })
})
</script>

<template>
  <div class="donut-wrap">
    <svg :width="size" :height="size" :viewBox="`0 0 ${size} ${size}`" role="img" aria-label="占比环形图">
      <circle
        :cx="cx"
        :cy="cy"
        :r="R"
        fill="none"
        stroke="var(--line-200)"
        :stroke-width="thickness" />
      <circle
        v-for="(s, i) in segs"
        :key="i"
        class="donut-seg"
        :style="{ '--i': i }"
        :cx="cx"
        :cy="cy"
        :r="R"
        fill="none"
        :stroke="s.color"
        :stroke-width="thickness"
        stroke-linecap="butt"
        :stroke-dasharray="`${s.dash} ${s.gap}`"
        :stroke-dashoffset="s.offset"
        :transform="`rotate(-90 ${cx} ${cy})`" />
      <text
        :x="cx"
        :y="cy - 4"
        text-anchor="middle"
        fill="var(--ink-900)"
        style="font: 700 26px var(--font-mono)">{{ total }}</text>
      <text
        :x="cx"
        :y="cy + 16"
        text-anchor="middle"
        fill="var(--ink-500)"
        style="font-size: 12px">{{ centerLabel }}</text>
    </svg>
    <div class="chart-legend">
      <span v-for="(s, i) in segs" :key="'l' + i">
        <i :style="{ background: s.color }"></i>{{ s.label }} · {{ s.pct }}%
      </span>
    </div>
  </div>
</template>

<style scoped>
.donut-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--s-4);
}
</style>
