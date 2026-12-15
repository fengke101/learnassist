import { env, pipeline } from '@huggingface/transformers'
import { transformersModelCache } from '../utils/modelStore'

env.allowRemoteModels = false
env.allowLocalModels = true
env.localModelPath = '/models/'
// 模型缓存走 IndexedDB（customCache）：http 访问时 Cache API 不可用，IDB 两种环境都能用
env.useBrowserCache = false
env.useCustomCache = true
env.customCache = transformersModelCache

const ctx = self as unknown as {
  postMessage: (m: unknown) => void
  onmessage: ((e: MessageEvent) => void) | null
}

const ortWasm = env.backends.onnx.wasm
if (ortWasm) {
  ortWasm.wasmPaths = {
    wasm: '/ort/ort-wasm-simd-threaded.wasm',
    mjs: '/ort/ort-wasm-simd-threaded.mjs',
  }
}

const DIM = 384

type Request = { type: 'embed'; id: number; texts: string[] }
type Reply =
  | { type: 'done'; id: number; vectors: number[][] }
  | { type: 'error'; id: number; message: string }

type Extractor = (
  input: string | string[],
  opts: Record<string, unknown>,
) => Promise<{ data: Float32Array | number[] }>

let pipe: Promise<Extractor> | null = null

function getPipe(): Promise<Extractor> {
  if (!pipe) {
    pipe = pipeline('feature-extraction', 'Xenova/all-MiniLM-L6-v2', {
      dtype: 'q8',
    }) as unknown as Promise<Extractor>
  }
  return pipe
}

ctx.onmessage = async (ev: MessageEvent<Request>) => {
  const msg = ev.data
  if (msg.type !== 'embed') return
  try {
    const extractor = await getPipe()
    const out = await extractor(msg.texts, { pooling: 'mean', normalize: true })
    const data = out.data
    const vectors: number[][] = []
    for (let i = 0; i < msg.texts.length; i++) {
      const v = new Array<number>(DIM)
      for (let j = 0; j < DIM; j++) v[j] = data[i * DIM + j] ?? 0
      vectors.push(v)
    }
    ctx.postMessage({ type: 'done', id: msg.id, vectors } as Reply)
  } catch (e) {
    ctx.postMessage({
      type: 'error',
      id: msg.id,
      message: e instanceof Error ? e.message : String(e),
    } as Reply)
  }
}
