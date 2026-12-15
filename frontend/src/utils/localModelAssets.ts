/**
 * 浏览器端本地模型的静态资源检查。
 *
 * <p>为什么要查：dev server（以及带 SPA fallback 的反代）对不存在的静态文件会返回
 * 200 + index.html。transformers.js 会把这个 200 当成模型文件缓存进 Cache API，
 * 之后就算补下了模型也一直报「protobuf parsing failed」，只能清浏览器数据。
 * 所以进入推理前先确认资源是真文件（非 HTML、体积达标），缺了直接给中文提示。
 */

export interface ModelAsset {
  label: string
  url: string
  /** 小于这个字节数就当作缺失（挡住 0 字节占位与 HTML 页面） */
  minBytes: number
  /** 浏览器里已缓存也算就绪：'transformers' = Cache API，'idb' = keyval-store */
  cache?: 'transformers' | 'idb'
  /** idb 缓存的键（tesseract.js 用 './<lang>.traineddata'） */
  cacheKey?: string
}

export const WHISPER_ASSETS: ModelAsset[] = [
  { label: 'Whisper 配置', url: '/models/Xenova/whisper-tiny/config.json', minBytes: 100, cache: 'transformers' },
  { label: 'Whisper 词表', url: '/models/Xenova/whisper-tiny/tokenizer.json', minBytes: 1000, cache: 'transformers' },
  { label: 'Whisper 生成配置', url: '/models/Xenova/whisper-tiny/generation_config.json', minBytes: 50, cache: 'transformers' },
  { label: 'Whisper 预处理配置', url: '/models/Xenova/whisper-tiny/preprocessor_config.json', minBytes: 50, cache: 'transformers' },
  { label: 'Whisper tokenizer 配置', url: '/models/Xenova/whisper-tiny/tokenizer_config.json', minBytes: 50, cache: 'transformers' },
  { label: 'Whisper 编码器', url: '/models/Xenova/whisper-tiny/onnx/encoder_model_quantized.onnx', minBytes: 9_000_000, cache: 'transformers' },
  { label: 'Whisper 解码器', url: '/models/Xenova/whisper-tiny/onnx/decoder_model_merged_quantized.onnx', minBytes: 25_000_000, cache: 'transformers' },
  { label: 'onnxruntime wasm', url: '/ort/ort-wasm-simd-threaded.wasm', minBytes: 10_000_000 },
  { label: 'onnxruntime 胶水', url: '/ort/ort-wasm-simd-threaded.mjs', minBytes: 10_000 },
]

export const MINILM_ASSETS: ModelAsset[] = [
  { label: 'MiniLM 配置', url: '/models/Xenova/all-MiniLM-L6-v2/config.json', minBytes: 100, cache: 'transformers' },
  { label: 'MiniLM 词表', url: '/models/Xenova/all-MiniLM-L6-v2/tokenizer.json', minBytes: 1000, cache: 'transformers' },
  { label: 'MiniLM tokenizer 配置', url: '/models/Xenova/all-MiniLM-L6-v2/tokenizer_config.json', minBytes: 50, cache: 'transformers' },
  { label: 'MiniLM 模型', url: '/models/Xenova/all-MiniLM-L6-v2/onnx/model_quantized.onnx', minBytes: 20_000_000, cache: 'transformers' },
]

export const OCR_ASSETS: ModelAsset[] = [
  { label: 'OCR worker', url: '/tesseract/worker.min.js', minBytes: 50_000 },
  { label: 'OCR 中文语言包（chi_sim）', url: '/tesseract/lang/chi_sim.traineddata.gz', minBytes: 1_000_000, cache: 'idb', cacheKey: './chi_sim.traineddata' },
  { label: 'OCR 运行时 js', url: '/tesseract/core/tesseract-core-relaxedsimd-lstm.wasm.js', minBytes: 3_000_000 },
  { label: 'OCR 运行时 wasm', url: '/tesseract/core/tesseract-core-relaxedsimd-lstm.wasm', minBytes: 2_000_000 },
]

async function hasInTransformersCache(url: string): Promise<boolean> {
  try {
    if (typeof caches === 'undefined') return false
    const c = await caches.open('transformers-cache')
    return (await c.match(url)) !== undefined
  } catch {
    return false
  }
}

/** tesseract.js 用 idb-keyval 把 gunzip 后的语言包放 keyval-store */
async function hasInKeyvalStore(key: string): Promise<boolean> {
  try {
    const dbs = await indexedDB.databases()
    if (!dbs.some((d) => d.name === 'keyval-store')) return false
    return await new Promise<boolean>((resolve) => {
      const req = indexedDB.open('keyval-store')
      req.onerror = () => resolve(false)
      req.onsuccess = () => {
        const db = req.result
        if (!db.objectStoreNames.contains('keyval')) {
          db.close()
          resolve(false)
          return
        }
        const getReq = db.transaction('keyval', 'readonly').objectStore('keyval').getKey(key)
        getReq.onsuccess = () => {
          resolve(getReq.result !== undefined)
          db.close()
        }
        getReq.onerror = () => {
          resolve(false)
          db.close()
        }
      }
    })
  } catch {
    return false
  }
}

async function isCachedInBrowser(a: ModelAsset): Promise<boolean> {
  if (a.cache === 'transformers') return hasInTransformersCache(a.url)
  if (a.cache === 'idb') return hasInKeyvalStore(a.cacheKey ?? a.url)
  return false
}

async function isAssetOk(a: ModelAsset): Promise<boolean> {
  if (await isCachedInBrowser(a)) return true
  try {
    const res = await fetch(a.url, { method: 'HEAD', cache: 'no-store' })
    if (!res.ok) return false
    const ct = (res.headers.get('content-type') ?? '').toLowerCase()
    if (ct.includes('text/html')) return false
    const len = Number(res.headers.get('content-length') ?? '0')
    return len >= a.minBytes
  } catch {
    return false
  }
}

/** 返回缺失的资源；全部就绪时为空数组 */
export async function findMissingAssets(assets: ModelAsset[]): Promise<ModelAsset[]> {
  const results = await Promise.all(assets.map(async (a) => ((await isAssetOk(a)) ? null : a)))
  return results.filter((x): x is ModelAsset => x !== null)
}

/**
 * 多用户在线部署的下载通道：从服务端透传代理（/api/local-models/proxy/**，
 * 服务端不落盘）把模型字节拉进浏览器自己的 Cache Storage（transformers-cache），
 * 之后 transformers.js 按 /models/... 的缓存键命中，不再访问网络。
 * 只处理 /models/ 下的权重；/ort、/tesseract 运行时随前端静态资源走。
 */
export async function downloadAssetsToBrowserCache(
  assets: ModelAsset[],
  onProgress?: (done: number, total: number) => void,
): Promise<{ downloaded: number; skipped: number }> {
  if (typeof caches === 'undefined') {
    throw new Error('当前浏览器不支持 Cache Storage，无法缓存本地模型')
  }
  const targets = assets.filter((a) => a.url.startsWith('/models/'))
  const cache = await caches.open('transformers-cache')
  const token = localStorage.getItem('la-token') ?? ''
  let downloaded = 0
  let skipped = 0
  let done = 0
  for (const a of targets) {
    const hit = await cache.match(a.url)
    if (hit) {
      skipped++
    } else {
      // /models/Xenova/whisper-tiny/config.json → /api/local-models/proxy/Xenova/whisper-tiny/config.json
      const proxyUrl = '/api/local-models/proxy/' + a.url.slice('/models/'.length)
      // 上游（hf-mirror）偶发 502，同文件重试两次再报错
      let res: Response | null = null
      let lastErr = ''
      for (let attempt = 1; attempt <= 3; attempt++) {
        try {
          res = await fetch(proxyUrl, { headers: token ? { 'la-token': token } : {} })
          if (res.ok) break
          lastErr = 'HTTP ' + res.status
        } catch (e) {
          lastErr = e instanceof Error ? e.message : String(e)
          res = null
        }
        if (attempt < 3) await new Promise((r) => setTimeout(r, 900 * attempt))
      }
      if (!res || !res.ok) {
        throw new Error(`下载失败（${lastErr}）：${a.label}`)
      }
      const buf = await res.arrayBuffer()
      if (buf.byteLength < a.minBytes) {
        throw new Error(`下载到的文件不完整：${a.label}（${buf.byteLength} 字节）`)
      }
      await cache.put(
        a.url,
        new Response(buf, {
          status: 200,
          headers: { 'content-type': 'application/octet-stream' },
        }),
      )
      downloaded++
    }
    done++
    onProgress?.(done, targets.length)
  }
  return { downloaded, skipped }
}

/** 模型文件没就位就抛中文错误，避免把 HTML 误当模型缓存 */
export async function requireAssets(assets: ModelAsset[], product: string): Promise<void> {
  const missing = await findMissingAssets(assets)
  if (missing.length > 0) {
    throw new Error(
      `${product}本地模型未就绪（缺：${missing.map((m) => m.label).join('、')}）。` +
        '请先在项目根运行 scripts/fetch-models.sh，再刷新页面重试。',
    )
  }
}