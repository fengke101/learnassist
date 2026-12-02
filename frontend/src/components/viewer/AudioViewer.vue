<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { formatDuration } from '@/utils/doc'
import type { TranscriptSegment } from '@/types/models'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()
const emit = defineEmits<{ (e: 'locate', payload: { timeMs: number }): void }>()

const duration = computed(() => props.content.durationMs ?? 0)
const waveform = computed(() => props.content.waveform ?? [])
const segments = computed<TranscriptSegment[]>(() => props.content.transcript ?? [])

const currentMs = ref(0)
const playing = ref(false)
let timer: number | null = null

const progress = computed(() => (duration.value ? (currentMs.value / duration.value) * 100 : 0))

const activeSegmentId = computed(() => {
  const hit = segments.value.find((s) => currentMs.value >= s.startMs && currentMs.value < s.endMs)
  return hit?.id ?? null
})

function stopTimer() {
  if (timer != null) {
    window.clearInterval(timer)
    timer = null
  }
}

function play() {
  if (!duration.value) return
  playing.value = true
  stopTimer()
  // 说明：暂无真实音频源，这里用定时器推进时间轴来演示交互
  timer = window.setInterval(() => {
    currentMs.value = Math.min(duration.value, currentMs.value + 200)
    if (currentMs.value >= duration.value) pause()
  }, 200)
}

function pause() {
  playing.value = false
  stopTimer()
}

function toggle() {
  if (playing.value) pause()
  else play()
}

function seek(ms: number) {
  currentMs.value = Math.max(0, Math.min(duration.value, ms))
}

function onWaveClick(e: MouseEvent) {
  const el = e.currentTarget as HTMLElement
  const rect = el.getBoundingClientRect()
  const ratio = (e.clientX - rect.left) / rect.width
  const ms = ratio * duration.value
  seek(ms)
  emit('locate', { timeMs: ms })
}

function jumpToSegment(s: TranscriptSegment) {
  seek(s.startMs)
  emit('locate', { timeMs: s.startMs })
}

watch(
  () => props.anchor?.timeMs,
  (t) => {
    if (t != null && t >= 0) seek(t)
  },
  { immediate: true },
)

onBeforeUnmount(stopTimer)
</script>

<template>
  <div class="audio">
    <div class="audio__player">
      <button class="play" :title="playing ? '暂停' : '播放'" @click="toggle">
        <span v-if="!playing">▶</span>
        <span v-else>❚❚</span>
      </button>

      <div class="audio__main">
        <div class="wave" @click="onWaveClick">
          <span
            v-for="(v, i) in waveform"
            :key="i"
            class="wave__bar"
            :class="{ 'is-past': (i / waveform.length) * 100 <= progress }"
            :style="{ height: Math.round(v * 100) + '%' }"
          />
          <i class="wave__cursor" :style="{ left: progress + '%' }" />
        </div>

        <div class="audio__time">
          <span>{{ formatDuration(currentMs) }}</span>
          <span>{{ formatDuration(duration) }}</span>
        </div>
      </div>
    </div>

    <div class="audio__body">
      <div class="audio__head">
        <span class="audio__title">转写文本</span>
        <span class="audio__sub">{{ segments.length }} 段 · 点击任意段可跳转</span>
      </div>

      <div v-if="!segments.length" class="audio__empty">这份录音还没有转写内容</div>

      <div v-else class="segs">
        <button
          v-for="s in segments"
          :key="s.id"
          class="seg"
          :class="{ 'is-active': s.id === activeSegmentId, 'is-cited': s.cited }"
          @click="jumpToSegment(s)"
        >
          <span class="seg__time">{{ formatDuration(s.startMs) }}</span>
          <span class="seg__text">{{ s.text }}</span>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.audio {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__player {
    flex: 0 0 auto;
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 16px 20px;
    background: var(--card);
    border-bottom: 1px solid var(--line);
  }

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__time {
    display: flex;
    justify-content: space-between;
    margin-top: 6px;
    font-size: 10.5px;
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }

  &__body {
    flex: 1;
    overflow-y: auto;
    min-height: 0;
    padding: 0 0 20px;
  }

  &__head {
    position: sticky;
    top: 0;
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 11px 20px;
    background: var(--bg);
    border-bottom: 1px solid var(--line);
    z-index: 2;
  }

  &__title {
    font-size: 12.5px;
    font-weight: 650;
    color: var(--text);
  }

  &__sub {
    font-size: 11px;
    color: var(--muted);
  }

  &__empty {
    padding: 40px 20px;
    text-align: center;
    font-size: 12px;
    color: var(--muted-2);
  }
}

.play {
  width: 38px;
  height: 38px;
  flex: 0 0 38px;
  display: grid;
  place-items: center;
  border: none;
  border-radius: 50%;
  background: var(--primary);
  color: #fff;
  font-size: 13px;
  cursor: pointer;
  transition: 0.14s;

  &:hover {
    background: var(--primary-d);
  }
}

.wave {
  position: relative;
  display: flex;
  align-items: center;
  gap: 1px;
  height: 56px;
  cursor: pointer;
  user-select: none;

  &__bar {
    flex: 1;
    min-width: 1px;
    border-radius: 1px;
    background: var(--line-2);
    transition: background 0.1s;

    &.is-past {
      background: var(--primary);
    }
  }

  &__cursor {
    position: absolute;
    top: 0;
    bottom: 0;
    width: 1.5px;
    background: var(--primary);
    opacity: 0.85;
    pointer-events: none;
  }
}

.segs {
  display: flex;
  flex-direction: column;
  padding: 8px 12px;
  gap: 2px;
}

.seg {
  display: flex;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  border: none;
  border-radius: 6px;
  background: none;
  text-align: left;
  cursor: pointer;
  font-family: inherit;
  transition: 0.14s;

  &:hover {
    background: var(--hover-bg);
  }

  &.is-active {
    background: var(--primary-soft);
  }

  &.is-cited &__time {
    color: var(--primary);
  }

  &__time {
    flex: 0 0 46px;
    font-size: 10.5px;
    color: var(--muted-2);
    font-variant-numeric: tabular-nums;
    padding-top: 2px;
  }

  &__text {
    flex: 1;
    font-size: 12.5px;
    line-height: 1.75;
    color: var(--text-2);
  }

  &.is-active &__text {
    color: var(--text);
  }
}
</style>
