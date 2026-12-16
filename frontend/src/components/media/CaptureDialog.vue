<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import {
  beginCamera,
  beginVoiceRecording,
  type CameraSession,
  type VoiceRecording,
} from '@/utils/mediaCapture'

/**
 * 录音 / 拍照弹窗（只有 HTTPS 安全上下文才能拿到 getUserMedia）。
 * 采完把 File 交给父组件：父组件复用文档库原本的上传流程（本地 ASR / OCR、transcript 时间锚点都照旧）。
 */
const props = defineProps<{ mode: 'voice' | 'camera' }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'captured', file: File): void }>()

const videoEl = ref<HTMLVideoElement | null>(null)
const status = ref<'starting' | 'active' | 'processing'>('starting')
const error = ref('')
const seconds = ref(0)

let voice: VoiceRecording | null = null
let camera: CameraSession | null = null
let tick: number | null = null

const mmss = computed(() => {
  const s = Math.max(0, Math.floor(seconds.value))
  return String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0')
})

function clearTick() {
  if (tick != null) {
    window.clearInterval(tick)
    tick = null
  }
}

function cleanup() {
  clearTick()
  if (voice) {
    voice.cancel()
    voice = null
  }
  if (camera) {
    camera.stop()
    camera = null
  }
}

function close() {
  cleanup()
  emit('close')
}

function mediaError(e: unknown, mode: 'voice' | 'camera'): string {
  const name = e instanceof DOMException ? e.name : ''
  if (name === 'NotAllowedError' || name === 'SecurityError') {
    return mode === 'voice'
      ? '没有麦克风权限。请在浏览器地址栏允许后重试。'
      : '没有摄像头权限。请在浏览器地址栏允许后重试。'
  }
  if (name === 'NotFoundError' || name === 'OverconstrainedError') {
    return mode === 'voice' ? '没有找到可用的麦克风。' : '没有找到可用的摄像头。'
  }
  const msg = e instanceof Error ? e.message : String(e)
  return (mode === 'voice' ? '无法录音：' : '无法打开摄像头：') + msg
}

onMounted(async () => {
  try {
    if (props.mode === 'voice') {
      voice = await beginVoiceRecording()
      status.value = 'active'
      tick = window.setInterval(() => {
        seconds.value = voice?.elapsed() ?? 0
      }, 200)
    } else {
      await nextTick()
      if (!videoEl.value) throw new Error('视频区域未就绪')
      camera = await beginCamera(videoEl.value)
      status.value = 'active'
    }
  } catch (e) {
    cleanup()
    status.value = 'processing'
    error.value = mediaError(e, props.mode)
  }
})

async function stopVoice() {
  if (!voice || status.value !== 'active') return
  status.value = 'processing'
  clearTick()
  const rec = voice
  voice = null
  try {
    const file = await rec.stop()
    emit('captured', file)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '录音转换失败'
  }
}

async function shoot() {
  if (!camera || status.value !== 'active') return
  status.value = 'processing'
  const cam = camera
  camera = null
  try {
    const file = await cam.capture()
    cam.stop()
    emit('captured', file)
  } catch (e) {
    cam.stop()
    error.value = e instanceof Error ? e.message : '拍照失败'
  }
}

onBeforeUnmount(cleanup)
</script>

<template>
  <div class="cap-mask" @click.self="close">
    <div class="cap-card" role="dialog" aria-modal="true">
      <div class="cap-head">
        <span class="cap-title">{{ mode === 'voice' ? '录音并上传' : '拍照上传' }}</span>
        <button class="cap-x" title="关闭" aria-label="关闭" @click="close">
          <AppIcon name="x" :size="16" />
        </button>
      </div>

      <div v-if="error" class="cap-error">
        <AppIcon name="alert" :size="18" />
        <p>{{ error }}</p>
      </div>

      <template v-else-if="mode === 'voice'">
        <div class="cap-voice">
          <div class="cap-dot" :class="{ 'is-on': status === 'active' }" />
          <div class="cap-time">{{ mmss }}</div>
          <p class="cap-hint">
            {{
              status === 'active'
                ? '正在录音，讲完点「停止并上传」。之后和上传音频文件同一条链路：本地转写或云端 ASR。'
                : status === 'processing'
                  ? '正在转换录音…'
                  : '正在打开麦克风…'
            }}
          </p>
        </div>
      </template>

      <template v-else>
        <div class="cap-video-wrap">
          <video ref="videoEl" class="cap-video" playsinline muted />
          <p v-if="status === 'starting'" class="cap-hint cap-hint--overlay">正在打开摄像头…</p>
        </div>
      </template>

      <div class="cap-actions">
        <button class="btn" :disabled="status === 'processing'" @click="close">取消</button>
        <button
          v-if="mode === 'voice'"
          class="btn btn--primary"
          :disabled="status !== 'active'"
          @click="stopVoice"
        >
          <AppIcon name="check" :size="14" /> 停止并上传（{{ mmss }}）
        </button>
        <button v-else class="btn btn--primary" :disabled="status !== 'active'" @click="shoot">
          <AppIcon name="image" :size="14" /> 拍照
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.cap-mask {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: grid;
  place-items: center;
  padding: 16px;
  background: rgba(20, 16, 12, 0.45);
}

.cap-card {
  width: min(420px, 100%);
  max-height: calc(100vh - 32px);
  overflow-y: auto;
  padding: 14px 16px 16px;
  border: 1px solid var(--line);
  border-radius: var(--r);
  background: var(--card);
  box-shadow: var(--sh-2);
  color: var(--text);
}

.cap-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.cap-title {
  flex: 1;
  font-size: 13px;
  font-weight: 650;
}

.cap-x {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 6px;
  background: none;
  color: var(--muted);
  cursor: pointer;

  &:hover {
    background: var(--hover-bg);
  }
}

.cap-voice {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 18px 0 6px;
}

.cap-dot {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: var(--line-2);

  &.is-on {
    background: var(--red);
    box-shadow: 0 0 0 6px var(--red-soft);
    animation: cap-pulse 1.2s infinite;
  }
}

@keyframes cap-pulse {
  50% {
    box-shadow: 0 0 0 10px transparent;
  }
}

.cap-time {
  font-size: 26px;
  font-weight: 650;
  letter-spacing: 0.5px;
  font-variant-numeric: tabular-nums;
}

.cap-hint {
  margin: 0;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--muted);
  text-align: center;
}

.cap-video-wrap {
  position: relative;
  overflow: hidden;
  border-radius: var(--r-sm);
  background: #000;
  aspect-ratio: 4 / 3;
}

.cap-video {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cap-hint--overlay {
  position: absolute;
  inset-inline: 0;
  bottom: 10px;
  color: #fff;
  text-shadow: 0 1px 2px rgba(0, 0, 0, 0.6);
}

.cap-error {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 6px 0;
  padding: 12px;
  border-radius: var(--r-sm);
  background: var(--red-soft);
  color: var(--red);
  font-size: 12.5px;
  line-height: 1.6;

  p {
    margin: 0;
  }
}

.cap-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 14px;
}

@media (max-width: 767.98px) {
  .cap-x {
    width: 44px;
    height: 44px;
  }
}
</style>
