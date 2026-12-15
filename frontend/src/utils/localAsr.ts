import { requireAssets, WHISPER_ASSETS } from './localModelAssets'

/**
 * 浏览器端语音转写：音频解码重采样到 16k 单声道，再交给 Worker 里的 Whisper。
 * 推理在 Worker 里跑，主线程不卡；模型权重放后端 data/models（/models/** 同源提供）。
 * 进推理前先确认资源就绪，避免把 dev server 的 HTML fallback 当模型缓存。
 */
type Reply =
  | { type: 'download'; progress: number }
  | { type: 'done'; text: string }
  | { type: 'error'; message: string }

export interface TranscribeProgress {
  /** 0-100 */
  percent: number
  stage: 'download' | 'run'
}

const TARGET_RATE = 16000

async function decodeToMono16k(file: File): Promise<Float32Array> {
  const ctx = new AudioContext()
  let decoded: AudioBuffer
  try {
    decoded = await ctx.decodeAudioData(await file.arrayBuffer())
  } finally {
    await ctx.close()
  }
  const frames = Math.max(1, Math.ceil(decoded.duration * TARGET_RATE))
  const off = new OfflineAudioContext(1, frames, TARGET_RATE)
  const src = off.createBufferSource()
  src.buffer = decoded
  src.connect(off.destination)
  src.start()
  return (await off.startRendering()).getChannelData(0).slice()
}

export async function transcribeAudio(
  file: File,
  onProgress?: (p: TranscribeProgress) => void,
): Promise<string> {
  await requireAssets(WHISPER_ASSETS, '语音识别')
  const audio = await decodeToMono16k(file)
  return new Promise<string>((resolve, reject) => {
    const worker = new Worker(new URL('../workers/asr.worker.ts', import.meta.url), {
      type: 'module',
    })
    const done = (fn: () => void) => {
      worker.terminate()
      fn()
    }
    worker.onmessage = (ev: MessageEvent<Reply>) => {
      const msg = ev.data
      if (msg.type === 'download') {
        onProgress?.({ percent: Math.round(msg.progress), stage: 'download' })
      } else if (msg.type === 'done') {
        done(() => resolve(msg.text.trim()))
      } else if (msg.type === 'error') {
        done(() => reject(new Error(msg.message || '本地转写失败')))
      }
    }
    worker.onerror = (ev) => {
      done(() => reject(new Error(ev.message || '本地转写失败')))
    }
    worker.postMessage({ type: 'transcribe', audio }, [audio.buffer])
  })
}
