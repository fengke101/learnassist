<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { documentApi } from '@/api/modules/document'
import { formatDuration } from '@/utils/doc'
import type { TranscriptSegment } from '@/types/models'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()
const emit = defineEmits<{ (e: 'locate', payload: { timeMs: number }): void }>()

const segments = computed<TranscriptSegment[]>(() => props.content.transcript ?? [])

/**
 * 真实音频播放。
 * 原始文件接口要带 la-token 头，<audio src="/api/..."> 拿不到，所以先用 rawBlob 取成 blob 再播放。
 */
let audio: HTMLAudioElement | null = null
let objectUrl: string | null = null

const loading = ref(false)
const loadError = ref('')
/** 真实音频元数据里的时长；内容接口给的 durationMs 兜底 */
const audioDurationMs = ref(0)
const currentMs = ref(0)
const playing = ref(false)

const duration = computed(() => audioDurationMs.value || props.content.durationMs || 0)
const progress = computed(() => (duration.value ? (currentMs.value / duration.value) * 100 : 0))

const activeSegmentId = computed(() => {
  const hit = segments.value.find((s) => currentMs.value >= s.startMs && currentMs.value < s.endMs)
  return hit?.id ?? null
})

/** 拿不到真实波形就用静态假峰，保证时间轴始终可点 */
const FALLBACK_WAVE = Array.from({ length: 48 }, (_, i) => 0.25 + 0.22 * Math.abs(Math.sin(i * 0.7)))
const decodedWave = ref<number[] | null>(null)
const waveform = computed<number[]>(() => {
  const fromContent = props.content.waveform
  if (fromContent && fromContent.length) return fromContent
  return decodedWave.value && decodedWave.value.length ? decodedWave.value : FALLBACK_WAVE
})

function setTime(ms: number) {
  if (audio) {
    try {
      audio.currentTime = Math.max(0, ms / 1000)
    } catch {
      /* 元数据还没就绪：loadedmetadata 里会再设一次 */
    }
  }
}

function seek(ms: number) {
  const limit = duration.value > 0 ? duration.value : ms
  const v = Math.max(0, Math.min(limit, ms))
  currentMs.value = v
  setTime(v)
}

function toggle() {
  if (!audio) return
  if (audio.paused) {
    void audio.play().catch((e: unknown) => {
      loadError.value = '无法播放：' + (e instanceof Error ? e.message : String(e))
    })
  } else {
    audio.pause()
  }
}

function onWaveClick(e: MouseEvent) {
  if (!duration.value) return
  const el = e.currentTarget as HTMLElement
  const rect = el.getBoundingClientRect()
  const ratio = rect.width ? (e.clientX - rect.left) / rect.width : 0
  const ms = Math.max(0, Math.min(1, ratio)) * duration.value
  seek(ms)
  emit('locate', { timeMs: ms })
}

function jumpToSegment(s: TranscriptSegment) {
  seek(s.startMs)
  emit('locate', { timeMs: s.startMs })
}

/** 从音频算一组波形峰值（64 格）；解码失败就保持假峰 */
async function buildWaveform(blob: Blob) {
  const Ctx: typeof AudioContext | undefined =
    window.AudioContext ??
    (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
  if (!Ctx) return
  const ctx = new Ctx()
  try {
    const buf = await ctx.decodeAudioData(await blob.arrayBuffer())
    const data = buf.getChannelData(0)
    const bars = 64
    const step = Math.max(1, Math.floor(data.length / bars))
    const inner = Math.max(1, Math.floor(step / 64))
    const peaks: number[] = []
    for (let i = 0; i < bars; i++) {
      let peak = 0
      for (let j = 0; j < step; j += inner) {
        const v = Math.abs(data[i * step + j] ?? 0)
        if (v > peak) peak = v
      }
      peaks.push(Math.max(0.08, Math.min(1, peak)))
    }
    decodedWave.value = peaks
  } catch {
    /* 解码不了（格式不支持）就保留假峰，不阻断播放器 */
  } finally {
    void ctx.close().catch(() => undefined)
  }
}

function disposeAudio() {
  if (audio) {
    audio.pause()
    audio.removeAttribute('src')
    audio.load()
    audio = null
  }
  if (objectUrl) {
    URL.revokeObjectURL(objectUrl)
    objectUrl = null
  }
  playing.value = false
}

async function loadAudio(docId: number) {
  disposeAudio()
  decodedWave.value = null
  audioDurationMs.value = 0
  currentMs.value = 0
  loadError.value = ''
  loading.value = true
  try {
    const blob = await documentApi.rawBlob(docId)
    objectUrl = URL.createObjectURL(blob)
    const a = new Audio(objectUrl)
    a.preload = 'metadata'
    a.addEventListener('loadedmetadata', () => {
      if (Number.isFinite(a.duration) && a.duration > 0) {
        audioDurationMs.value = Math.round(a.duration * 1000)
      }
      // 首屏带着 ?t= 进来时，时间点要等元数据就绪才设得上
      const at = props.anchor?.timeMs
      if (at != null && at >= 0) {
        currentMs.value = at
        setTime(at)
      }
    })
    a.addEventListener('timeupdate', () => {
      currentMs.value = Math.round(a.currentTime * 1000)
    })
    a.addEventListener('play', () => {
      playing.value = true
    })
    a.addEventListener('pause', () => {
      playing.value = false
    })
    a.addEventListener('ended', () => {
      playing.value = false
      currentMs.value = duration.value
    })
    a.addEventListener('error', () => {
      loadError.value = '音频加载失败，无法播放'
    })
    audio = a
    void buildWaveform(blob)
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '音频加载失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => props.content.docId,
  (id) => {
    if (id != null && id > 0) void loadAudio(id)
  },
  { immediate: true },
)

watch(
  () => props.anchor?.timeMs,
  (t) => {
    if (t != null && t >= 0 && Math.abs(t - currentMs.value) >= 1) {
      currentMs.value = t
      setTime(t)
    }
  },
)

onBeforeUnmount(disposeAudio)
</script>

<template>
  <div class="audio">
    <div class="audio__player">
      <button class="play" :title="playing ? '暂停' : '播放'" :disabled="loading" @click="toggle">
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
            :style="{ height: Math.max(8, Math.round(v * 100)) + '%' }"
          />
          <i class="wave__cursor" :style="{ left: progress + '%' }" />
        </div>

        <div class="audio__time">
          <span>{{ formatDuration(currentMs) }}</span>
          <span v-if="loadError" class="audio__err">{{ loadError }}</span>
          <span v-else>{{ formatDuration(duration) }}</span>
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

.audio__err {
  color: var(--red);
}

.play:disabled {
  opacity: 0.5;
  cursor: default;
}
</style>
