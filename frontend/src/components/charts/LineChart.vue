<script setup lang="ts">
import { computed } from 'vue'
import type { StatPoint } from '@/types/models'

const props = withDefaults(
  defineProps<{
    points: StatPoint[]
    height?: number
  }>(),
  { height: 250 },
)

const W = 720
const PAD_L = 46
const PAD_R = 46
const PAD_T = 16
const PAD_B = 30

const innerW = W - PAD_L - PAD_R
const innerH = computed(() => props.height - PAD_T - PAD_B)

const n = computed(() => props.points.length)
const maxCount = computed(() => {
  const m = Math.max(1, ...props.points.map((p) => p.helpCount))
  return Math.ceil(m / 4) * 4
})

const x = (i: number) => (n.value <= 1 ? PAD_L + innerW / 2 : PAD_L + (i / (n.value - 1)) * innerW)
const yRate = (v: number) => PAD_T + (1 - v / 100) * innerH.value
const yCount = (v: number) => PAD_T + (1 - v / maxCount.value) * innerH.value

/** 折线点串 */
const rateLine = computed(() =>
  props.points.map((p, i) => `${x(i).toFixed(1)},${yRate(p.independentRate).toFixed(1)}`).join(' '),
)
const countLine = computed(() =>
  props.points.map((p, i) => `${x(i).toFixed(1)},${yCount(p.helpCount).toFixed(1)}`).join(' '),
)

/** 圆点：点太多时只画一部分，避免糊成一片 */
const dots = computed(() => {
  const step = n.value > 14 ? Math.ceil(n.value / 8) : 1
  return props.points
    .map((p, i) => ({ i, v: p.independentRate }))
    .filter((d) => d.i % step === 0 || d.i === n.value - 1)
})

/** X 轴标签最多 6 个 */
const xTicks = computed(() => {
  if (n.value === 0) return []
  const want = Math.min(6, n.value)
  const step = Math.max(1, Math.floor((n.value - 1) / Math.max(1, want - 1)))
  const out: { i: number; label: string }[] = []
  for (let i = 0; i < n.value; i += step) {
    out.push({ i, label: props.points[i]!.date })
  }
  const last = n.value - 1
  if (out[out.length - 1]?.i !== last) out.push({ i: last, label: props.points[last]!.date })
  return out
})

const yTicks = [0, 25, 50, 75, 100]
</script>

<template>
  <div class="chart">
    <svg :viewBox="`0 0 ${W} ${height}`" preserveAspectRatio="none" class="chart__svg">
      <!-- 网格 -->
      <g>
        <line
          v-for="t in yTicks"
          :key="'g' + t"
          :x1="PAD_L"
          :x2="W - PAD_R"
          :y1="yRate(t)"
          :y2="yRate(t)"
          class="grid"
          :class="{ 'grid--base': t === 0 }"
        />
      </g>

      <!-- 左轴：独立完成率 -->
      <g>
        <text
          v-for="t in yTicks"
          :key="'l' + t"
          :x="PAD_L - 8"
          :y="yRate(t) + 3.5"
          class="axis"
          text-anchor="end"
        >
          {{ t }}
        </text>
      </g>

      <!-- 右轴：求助次数 -->
      <g>
        <text
          v-for="t in [0, 0.5, 1]"
          :key="'r' + t"
          :x="W - PAD_R + 8"
          :y="PAD_T + (1 - t) * innerH + 3.5"
          class="axis"
          text-anchor="start"
        >
          {{ Math.round(maxCount * t) }}
        </text>
      </g>

      <!-- 求助次数（虚线） -->
      <polyline v-if="n > 1" :points="countLine" class="line line--count" />
      <!-- 独立完成率（实线） -->
      <polyline v-if="n > 1" :points="rateLine" class="line line--rate" />

      <!-- 数据点 -->
      <circle
        v-for="d in dots"
        :key="'d' + d.i"
        :cx="x(d.i)"
        :cy="yRate(d.v)"
        r="2.6"
        class="dot"
      />

      <!-- X 轴标签 -->
      <text
        v-for="t in xTicks"
        :key="'x' + t.i"
        :x="x(t.i)"
        :y="height - 10"
        class="axis"
        text-anchor="middle"
      >
        {{ t.label }}
      </text>
    </svg>
  </div>
</template>

<style scoped lang="scss">
.chart {
  width: 100%;

  &__svg {
    width: 100%;
    height: auto;
    display: block;
    overflow: visible;
  }
}

.grid {
  stroke: var(--line);
  stroke-width: 1;
  stroke-dasharray: 3 5;
  opacity: 0.7;

  &--base {
    stroke-dasharray: none;
    opacity: 1;
  }
}

.axis {
  fill: var(--muted-2);
  font-size: 9px;
  font-family: inherit;
}

.line {
  fill: none;
  stroke-linecap: round;
  stroke-linejoin: round;

  &--rate {
    stroke: var(--primary);
    stroke-width: 2.2;
  }

  &--count {
    stroke: var(--muted-2);
    stroke-width: 1.4;
    stroke-dasharray: 4 3;
  }
}

.dot {
  fill: var(--primary);
}
</style>
