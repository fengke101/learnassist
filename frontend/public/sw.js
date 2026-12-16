/* 问渠智学 PWA Service Worker。
 *
 * 只缓存应用壳与带哈希的静态资源；/api、/models、/ort、/tesseract、/hf 一律不拦（走网络）。
 * 导航请求 network-first：离线时回退到已缓存的 /（index.html）。
 * 改版本号即可让旧缓存失效：VERSION。
 */
const VERSION = 'la-shell-v2'
const SHELL = ['/', '/manifest.json', '/icons/icon-192.png', '/icons/icon-512.png']
const PASS_PREFIXES = ['/api/', '/models/', '/ort/', '/tesseract/', '/hf/']

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(VERSION)
      .then((cache) => cache.addAll(SHELL))
      .then(() => self.skipWaiting()),
  )
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== VERSION).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  )
})

self.addEventListener('fetch', (event) => {
  const req = event.request
  if (req.method !== 'GET') return
  const url = new URL(req.url)
  if (url.origin !== self.location.origin) return
  if (PASS_PREFIXES.some((p) => url.pathname.startsWith(p))) return

  // 页面导航：网络优先，离线回退应用壳
  if (req.mode === 'navigate') {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok) {
            const copy = res.clone()
            caches.open(VERSION).then((c) => c.put('/', copy)).catch(() => undefined)
          }
          return res
        })
        .catch(() => caches.match('/').then((hit) => hit || Response.error())),
    )
    return
  }

  // 静态资源：缓存优先（带哈希，缓存命中即最新），未命中再取网络并写入
  if (url.pathname.startsWith('/assets/') || url.pathname.startsWith('/icons/')) {
    event.respondWith(
      caches.match(req).then((hit) => {
        if (hit) return hit
        return fetch(req).then((res) => {
          if (res.ok) {
            const copy = res.clone()
            caches.open(VERSION).then((c) => c.put(req, copy)).catch(() => undefined)
          }
          return res
        })
      }),
    )
  }
})
