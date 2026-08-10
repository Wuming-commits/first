<script setup>
import { computed } from 'vue'

const props = defineProps({
  items: { type: Array, default: () => [] }, // [{ label, value, color }]
  height: { type: Number, default: 220 }
})

const W = 560
const H = computed(() => props.height)
const pad = { t: 22, r: 14, b: 30, l: 36 }
const innerW = computed(() => W - pad.l - pad.r)
const innerH = computed(() => H.value - pad.t - pad.b)

const max = computed(() => Math.max(...props.items.map((i) => i.value), 1))
const n = computed(() => props.items.length || 1)
const slot = computed(() => innerW.value / n.value)
const barW = computed(() => Math.min(46, slot.value * 0.5))

const bars = computed(() =>
  props.items.map((it, i) => {
    const h = (it.value / max.value) * innerH.value
    const x = pad.l + i * slot.value + slot.value / 2 - barW.value / 2
    const y = pad.t + innerH.value - h
    return { ...it, x, y, h, i }
  })
)

const gridY = computed(() => [0, 0.5, 1].map((t) => ({
  y: pad.t + innerH.value - t * innerH.value,
  val: Math.round(t * max.value)
})))
</script>

<template>
  <svg class="chart-svg" :viewBox="`0 0 ${W} ${H}`" role="img" aria-label="柱状图">
    <g>
      <line
        v-for="(g, i) in gridY"
        :key="'g' + i"
        class="grid-line"
        :x1="pad.l"
        :x2="W - pad.r"
        :y1="g.y"
        :y2="g.y" />
    </g>
    <g class="axis-text">
      <text v-for="(g, i) in gridY" :key="'y' + i" :x="pad.l - 8" :y="g.y + 3" text-anchor="end">{{ g.val }}</text>
    </g>
    <g v-for="(b, i) in bars" :key="i">
      <rect
        class="bar"
        :style="{ '--i': i }"
        :x="b.x"
        :y="b.y"
        :width="barW"
        :height="Math.max(2, b.h)"
        :rx="5"
        :fill="b.color" />
      <text
        :x="b.x + barW / 2"
        :y="b.y - 6"
        text-anchor="middle"
        fill="var(--ink-700)"
        style="font: 700 12px var(--font-mono)">{{ b.value }}</text>
      <text
        :x="b.x + barW / 2"
        :y="H - 10"
        text-anchor="middle"
        fill="var(--ink-500)"
        style="font-size: 11px">{{ b.label }}</text>
    </g>
  </svg>
</template>
