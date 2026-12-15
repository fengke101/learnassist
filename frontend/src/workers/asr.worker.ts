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

type Request = { type: 'transcribe'; audio: Float32Array; language?: string }
type Reply =
  | { type: 'download'; progress: number }
  | { type: 'done'; text: string }
  | { type: 'error'; message: string }

type AsrFn = (
  audio: Float32Array,
  opts: Record<string, unknown>,
) => Promise<{ text: string } | { text: string }[]>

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
    })
    const text = (Array.isArray(out) ? out.map((o) => o.text).join('') : out.text) ?? ''
    ctx.postMessage({ type: 'done', text } as Reply)
  } catch (e) {
    ctx.postMessage({
      type: 'error',
      message: e instanceof Error ? e.message : String(e),
    } as Reply)
  }
}
