<script setup>
import { computed } from 'vue'

let uid = 0
const gid = `area-grad-${++uid}`

const props = defineProps({
  data: { type: Array, default: () => [] },
  labels: { type: Array, default: () => [] },
  height: { type: Number, default: 220 },
  color: { type: String, default: 'var(--accent-400)' }
})

const W = 640
const H = computed(() => props.height)
const pad = { t: 18, r: 18, b: 28, l: 40 }
const innerW = computed(() => W - pad.l - pad.r)
const innerH = computed(() => H.value - pad.t - pad.b)

const minMax = computed(() => {
  const d = props.data
  if (!d.length) return { min: 0, max: 1 }
  let min = Math.min(...d)
  let max = Math.max(...d)
  if (min === max) {
    min -= 1
    max += 1
  }
  return { min, max }
})

const pts = computed(() => {
  const { min, max } = minMax.value
  const d = props.data
  const span = max - min || 1
  return d.map((v, i) => {
    const x = pad.l + (d.length === 1 ? innerW.value / 2 : (i / (d.length - 1)) * innerW.value)
    const y = pad.t + innerH.value - ((v - min) / span) * innerH.value
    return [x, y]
  })
})

const linePath = computed(() =>
  pts.value.map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)} ${p[1].toFixed(1)}`).join(' ')
)
const areaPath = computed(() => {
  if (!pts.value.length) return ''
  const f = pts.value[0]
  const l = pts.value[pts.value.length - 1]
  return `${linePath.value} L${l[0].toFixed(1)} ${pad.t + innerH.value} L${f[0].toFixed(1)} ${pad.t + innerH.value} Z`
})
const gridY = computed(() => {
  const { min, max } = minMax.value
  return [0, 0.25, 0.5, 0.75, 1].map((t) => ({
    y: pad.t + innerH.value - t * innerH.value,
    val: min + t * (max - min)
  }))
})
const labelPositions = computed(() => {
  const labels = props.labels
  const n = labels.length
  if (!n) return []
  const step = Math.max(1, Math.ceil(n / 7))
  const out = []
  for (let i = 0; i < n; i += step) {
    const x = pad.l + (n === 1 ? innerW.value / 2 : (i / (n - 1)) * innerW.value)
    out.push({ x, text: labels[i] })
  }
  if ((n - 1) % step !== 0) {
    out.push({ x: pad.l + innerW.value, text: labels[n - 1] })
  }
  return out
})
const last = computed(() => pts.value[pts.value.length - 1] || [pad.l, pad.t])
const pathLen = computed(() => {
  let len = 0
  for (let i = 1; i < pts.value.length; i++) {
    len += Math.hypot(pts.value[i][0] - pts.value[i - 1][0], pts.value[i][1] - pts.value[i - 1][1])
  }
  return Math.ceil(len) || 1
})
</script>

<template>
  <svg class="chart-svg" :viewBox="`0 0 ${W} ${H}`" :style="{ '--len': pathLen }" role="img" aria-label="趋势折线图">
    <defs>
      <linearGradient :id="gid" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" :stop-color="color" stop-opacity="0.34" />
        <stop offset="100%" :stop-color="color" stop-opacity="0" />
      </linearGradient>
    </defs>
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
      <text
        v-for="(g, i) in gridY"
        :key="'y' + i"
        :x="pad.l - 8"
        :y="g.y + 3"
        text-anchor="end">{{ Math.round(g.val) }}</text>
    </g>
    <path class="area-fill" :d="areaPath" :fill="`url(#${gid})`" />
    <path class="line-path draw" :d="linePath" :style="{ stroke: color }" />
    <circle :cx="last[0]" :cy="last[1]" r="4" :fill="color" stroke="var(--surface-1)" stroke-width="2" />
    <g class="axis-text">
      <text
        v-for="(lp, i) in labelPositions"
        :key="'x' + i"
        :x="lp.x"
        :y="H - 8"
        text-anchor="middle">{{ lp.text }}</text>
    </g>
  </svg>
</template>
