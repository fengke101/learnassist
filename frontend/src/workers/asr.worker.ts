import { env, pipeline } from '@huggingface/transformers'
import { transformersModelCache } from '../utils/modelStore'

env.allowRemoteModels = false
env.allowLocalModels = true
env.localModelPath = '/models/'
// 模型缓存走 IndexedDB（customCache）：http 访问时 Cache API 不可用，IDB 两种环境都能用
env.useBrowserCache = false
env.useCustomCache = true
env.customCache = transformersModelCache
const ortWasm = env.backends.onnx.wasm
if (!ortWasm) {
  throw new Error('ONNX wasm 后端不可用')
}
ortWasm.wasmPaths = {
  wasm: '/ort/ort-wasm-simd-threaded.wasm',
  mjs: '/ort/ort-wasm-simd-threaded.mjs',
}

const ctx = self as unknown as {
  postMessage: (m: unknown) => void
  onmessage: ((e: MessageEvent) => void) | null
}

type Request = { type: 'transcribe'; audio: Float32Array; language?: string; durationMs?: number }
type Segment = { startMs: number; endMs: number; text: string }
type Reply =
  | { type: 'download'; progress: number }
  | { type: 'done'; text: string; segments: Segment[] }
  | { type: 'error'; message: string }

/** Whisper 输出的分段：timestamp 是秒，可能没有结束时间（null） */
type AsrChunk = { timestamp?: [number, number | null]; text?: string }
type AsrOutput = { text?: string; chunks?: AsrChunk[] }
type AsrFn = (
  audio: Float32Array,
  opts: Record<string, unknown>,
) => Promise<AsrOutput | AsrOutput[]>

let pipe: Promise<AsrFn> | null = null

function getPipe(): Promise<AsrFn> {
  if (!pipe) {
    pipe = pipeline('automatic-speech-recognition', 'Xenova/whisper-tiny', {
      dtype: 'q8',
      progress_callback: (p: unknown) => {
        const e = p as { status?: string; progress?: number }
        if (e.status === 'progress') {
          ctx.postMessage({ type: 'download', progress: e.progress ?? 0 } as Reply)
        }
      },
    }) as unknown as Promise<AsrFn>
  }
  return pipe
}

/**
 * Whisper 的时间戳分段（秒）→ 毫秒。
 * 末段可能没有结束时间（null）：用下一段的起点，或音频总时长兜底。
 */
function toSegments(chunks: AsrChunk[], durationMs?: number): Segment[] {
  const out: Segment[] = []
  for (let i = 0; i < chunks.length; i++) {
    const c = chunks[i]!
    const text = (c.text ?? '').trim()
    if (!text) continue
    const ts = c.timestamp
    const startRaw = ts?.[0]
    const endRaw = ts?.[1]
    const lastEndSec = out.length ? out[out.length - 1]!.endMs / 1000 : 0
    const startSec = typeof startRaw === 'number' ? startRaw : lastEndSec
    let endSec = typeof endRaw === 'number' ? endRaw : NaN
    if (!Number.isFinite(endSec)) {
      const nextStart = chunks[i + 1]?.timestamp?.[0]
      endSec =
        typeof nextStart === 'number'
          ? nextStart
          : durationMs != null && durationMs > 0
            ? durationMs / 1000
            : startSec + 2
    }
    const startMs = Math.max(0, Math.round(startSec * 1000))
    const endMs = Math.max(startMs, Math.round(endSec * 1000))
    out.push({ startMs, endMs, text })
  }
  return out
}

ctx.onmessage = async (ev: MessageEvent<Request>) => {
  const msg = ev.data
  if (msg.type !== 'transcribe') return
  try {
    const asr = await getPipe()
    const out = await asr(msg.audio, {
      language: msg.language ?? 'zh',
      task: 'transcribe',
      chunk_length_s: 30,
      stride_length_s: 5,
      return_timestamps: true,
    })
    const one = Array.isArray(out) ? out[0] : out
    const text = one?.text ?? ''
    const segments = toSegments(one?.chunks ?? [], msg.durationMs)
    ctx.postMessage({ type: 'done', text, segments } as Reply)
  } catch (e) {
    ctx.postMessage({
      type: 'error',
      message: e instanceof Error ? e.message : String(e),
    } as Reply)
  }
}
