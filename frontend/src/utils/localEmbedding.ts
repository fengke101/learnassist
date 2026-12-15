import { requireAssets, MINILM_ASSETS } from './localModelAssets'

/**
 * 浏览器端句向量：all-MiniLM-L6-v2（384 维，q8）。
 * Worker 常驻（索引时会被反复调用），模型加载一次后复用。
 */
type Reply =
  | { type: 'done'; id: number; vectors: number[][] }
  | { type: 'error'; id: number; message: string }

let worker: Worker | null = null
let seq = 0
const pending = new Map<number, { resolve: (v: number[][]) => void; reject: (e: Error) => void }>()

function getWorker(): Worker {
  if (!worker) {
    worker = new Worker(new URL('../workers/embedding.worker.ts', import.meta.url), {
      type: 'module',
    })
    const w = worker
    w.onmessage = (ev: MessageEvent<Reply>) => {
      const msg = ev.data
      const p = pending.get(msg.id)
      if (!p) return
      pending.delete(msg.id)
      if (msg.type === 'done') p.resolve(msg.vectors)
      else p.reject(new Error(msg.message || '本地向量模型出错'))
    }
    w.onerror = (ev) => {
      const err = new Error(ev.message || '本地向量模型加载失败')
      for (const p of pending.values()) p.reject(err)
      pending.clear()
      w.terminate()
      if (worker === w) worker = null
    }
  }
  return worker
}

export async function embedTexts(texts: string[]): Promise<number[][]> {
  await requireAssets(MINILM_ASSETS, '句向量')
  if (!texts.length) return []
  return new Promise<number[][]>((resolve, reject) => {
    const id = ++seq
    pending.set(id, { resolve, reject })
    getWorker().postMessage({ type: 'embed', id, texts })
  })
}

export async function embedText(text: string): Promise<number[]> {
  const [v] = await embedTexts([text])
  if (!v) throw new Error('本地向量模型没有返回结果')
  return v
}
