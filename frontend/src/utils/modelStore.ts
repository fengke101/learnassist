/**
 * 浏览器端模型缓存（IndexedDB）。
 *
 * <p>为什么不用 Cache Storage：Cache API 只在安全上下文（HTTPS / localhost）里存在，
 * 直接用 http://<服务器IP>:9090 访问时 `caches` 是 undefined。IndexedDB 在 http 下也能用。
 * 同一份存储被页面（下载/预检）和 Worker（transformers.js 的 customCache）共用。
 */

const DB_NAME = 'learnassist-models'
const STORE = 'files'

interface StoredFile {
  buf: ArrayBuffer
  contentType?: string
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('当前浏览器不支持 IndexedDB'))
      return
    }
    const req = indexedDB.open(DB_NAME, 1)
    req.onupgradeneeded = () => {
      const db = req.result
      if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE)
    }
    req.onsuccess = () => resolve(req.result)
    req.onerror = () => reject(req.error ?? new Error('打开模型缓存失败'))
  })
}

function txDone(tx: IDBTransaction): Promise<void> {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve()
    tx.onerror = () => reject(tx.error ?? new Error('模型缓存事务失败'))
    tx.onabort = () => reject(tx.error ?? new Error('模型缓存事务中止'))
  })
}

export async function modelCacheMatch(key: string): Promise<Response | undefined> {
  const db = await openDb()
  try {
    const rec = await new Promise<StoredFile | undefined>((resolve, reject) => {
      const req = db.transaction(STORE, 'readonly').objectStore(STORE).get(key)
      req.onsuccess = () => resolve(req.result as StoredFile | undefined)
      req.onerror = () => reject(req.error)
    })
    if (!rec) return undefined
    return new Response(rec.buf, {
      status: 200,
      headers: { 'content-type': rec.contentType ?? 'application/octet-stream' },
    })
  } finally {
    db.close()
  }
}

export async function modelCachePut(
  key: string,
  data: ArrayBuffer,
  contentType = 'application/octet-stream',
): Promise<void> {
  const db = await openDb()
  try {
    const tx = db.transaction(STORE, 'readwrite')
    tx.objectStore(STORE).put({ buf: data, contentType } as StoredFile, key)
    await txDone(tx)
  } finally {
    db.close()
  }
}

export async function modelCacheKeys(): Promise<string[]> {
  const db = await openDb()
  try {
    return await new Promise<string[]>((resolve, reject) => {
      const req = db.transaction(STORE, 'readonly').objectStore(STORE).getAllKeys()
      req.onsuccess = () => resolve((req.result as IDBValidKey[]).map(String))
      req.onerror = () => reject(req.error)
    })
  } finally {
    db.close()
  }
}

/** 给 transformers.js 的 customCache（env.useCustomCache = true; env.customCache = ...） */
export const transformersModelCache = {
  async match(key: string): Promise<Response | undefined> {
    return modelCacheMatch(key)
  },
  async put(
    key: string,
    response: Response,
    onProgress?: (data: { progress: number; loaded: number; total: number }) => void,
  ): Promise<void> {
    const buf = await response.arrayBuffer()
    onProgress?.({ progress: 100, loaded: buf.byteLength, total: buf.byteLength })
    await modelCachePut(key, buf, response.headers.get('content-type') ?? 'application/octet-stream')
  },
}
