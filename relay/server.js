'use strict'

/**
 * 问渠智学内置公网中继（Node.js）
 * - 电脑端通过 WebSocket (/relay/agent) 主动连入，不需要开放家庭宽带端口；
 * - 手机通过 https://<host>/relay/<sessionId>/<secret>/... 访问，转发到电脑端本地后端；
 * - 支持分块转发请求/响应（大文件、SSE 流式）、会话过期与断线重连；
 * - 不存储业务数据，不记录请求体与 token。
 */
const http = require('node:http')
const crypto = require('node:crypto')
const { WebSocketServer, WebSocket } = require('ws')

const PORT = Number(process.env.RELAY_PORT || 19443)
const HOST = process.env.RELAY_HOST || '0.0.0.0'
const PUBLIC_BASE = String(process.env.RELAY_PUBLIC_BASE || 'https://111.228.17.185:8443').replace(/\/+$/, '')
const MAX_BODY = Number(process.env.RELAY_MAX_BODY_MB || 100) * 1024 * 1024
const SESSION_TTL = Number(process.env.RELAY_SESSION_TTL_MS || 120000)
const MAX_SESSIONS = Number(process.env.RELAY_MAX_SESSIONS || 100)
const ORIGIN_RE = /^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/i
const HOP = new Set([
  'host', 'connection', 'upgrade', 'proxy-connection', 'transfer-encoding', 'content-length',
  'keep-alive', 'accept-encoding', 'x-forwarded-for', 'x-real-ip', 'forwarded',
  'cf-connecting-ip', 'cf-ray', 'cf-visitor', 'proxy-authorization',
])

const sessions = new Map()
let seq = 0

function log(...args) {
  console.log(new Date().toISOString(), ...args)
}

function newId(bytes) {
  return crypto.randomBytes(bytes).toString('base64url')
}

function safeEqual(a, b) {
  const ba = Buffer.from(String(a ?? ''))
  const bb = Buffer.from(String(b ?? ''))
  if (ba.length === 0 || ba.length !== bb.length) return false
  return crypto.timingSafeEqual(ba, bb)
}

function corsHeaders(req) {
  const origin = req && req.headers ? req.headers.origin : null
  const out = { Vary: 'Origin' }
  if (origin && ORIGIN_RE.test(origin)) {
    out['Access-Control-Allow-Origin'] = origin
    out['Access-Control-Allow-Credentials'] = 'true'
  }
  return out
}

function jsonError(req, res, status, message) {
  if (res.writableEnded) return
  const headers = Object.assign({ 'Content-Type': 'application/json;charset=utf-8' }, corsHeaders(req))
  try {
    res.writeHead(status, headers)
    res.end(JSON.stringify({ code: 10000, message, data: null, traceId: null }))
  } catch { /* 客户端已断开 */ }
}

function sendAgent(session, obj) {
  const ws = session.agent
  if (!ws || ws.readyState !== WebSocket.OPEN) return false
  try {
    ws.send(JSON.stringify(obj))
    return true
  } catch {
    return false
  }
}

function sendRegistered(ws, session) {
  try {
    ws.send(JSON.stringify({
      type: 'registered',
      sessionId: session.id,
      secret: session.secret,
      publicUrl: PUBLIC_BASE + '/relay/' + session.id + '/' + session.secret,
    }))
  } catch { /* 忽略 */ }
}

function failPending(session, message) {
  for (const [reqId, pending] of session.pending) {
    session.pending.delete(reqId)
    if (pending.ended) continue
    pending.ended = true
    try {
      if (!pending.started) {
        jsonError(pending.req, pending.res, 502, message)
      } else if (!pending.res.writableEnded) {
        pending.res.end()
      }
    } catch { /* 忽略 */ }
  }
}

function scheduleCleanup(session) {
  if (session.cleanupTimer) clearTimeout(session.cleanupTimer)
  session.cleanupTimer = setTimeout(() => {
    session.cleanupTimer = null
    if (!session.agent) {
      sessions.delete(session.id)
      log('session removed', session.id)
    }
  }, SESSION_TTL)
  if (session.cleanupTimer.unref) session.cleanupTimer.unref()
}

function attachAgent(session, ws) {
  if (session.cleanupTimer) {
    clearTimeout(session.cleanupTimer)
    session.cleanupTimer = null
  }
  if (session.agent && session.agent !== ws) {
    try { session.agent.close(4000, 'replaced') } catch { /* 忽略 */ }
    failPending(session, '电脑端中继连接已替换')
  }
  session.agent = ws
  session.disconnectedAt = 0
}

function onAgentConnection(ws) {
  ws._alive = true
  ws.on('pong', () => { ws._alive = true })
  ws.on('error', () => {})
  let session = null

  ws.on('message', (raw) => {
    let msg
    try { msg = JSON.parse(raw.toString()) } catch { return }
    if (!msg || typeof msg !== 'object') return

    if (msg.type === 'register') {
      if (session) {
        sendRegistered(ws, session)
        return
      }
      let resumed = null
      if (msg.resume && typeof msg.resume.sessionId === 'string' && typeof msg.resume.secret === 'string') {
        const s = sessions.get(msg.resume.sessionId)
        if (s && safeEqual(s.secret, msg.resume.secret)) resumed = s
      }
      if (resumed) {
        attachAgent(resumed, ws)
        session = resumed
        sendRegistered(ws, resumed)
        log('session resumed', resumed.id)
        return
      }
      if (sessions.size >= MAX_SESSIONS) {
        try { ws.close(1013, 'busy') } catch { /* 忽略 */ }
        return
      }
      const s = { id: newId(9), secret: newId(18), agent: null, pending: new Map(), disconnectedAt: 0, cleanupTimer: null }
      sessions.set(s.id, s)
      attachAgent(s, ws)
      session = s
      sendRegistered(ws, s)
      log('session created', s.id)
      return
    }

    if (!session) return
    const reqId = msg.reqId
    const pending = reqId ? session.pending.get(reqId) : null
    if (msg.type === 'responseStart') {
      if (!pending || pending.ended || pending.started) return
      pending.started = true
      const headers = Object.assign({}, msg.headers || {})
      for (const k of Object.keys(headers)) {
        const lk = k.toLowerCase()
        if (HOP.has(lk) || lk.startsWith('access-control-')) delete headers[k]
      }
      Object.assign(headers, corsHeaders(pending.req))
      headers['X-Accel-Buffering'] = 'no'
      try {
        pending.res.writeHead(Number(msg.status) > 0 ? Number(msg.status) : 502, headers)
        if (typeof pending.res.flushHeaders === 'function') pending.res.flushHeaders()
      } catch {
        pending.ended = true
        session.pending.delete(reqId)
      }
      return
    }
    if (msg.type === 'responseChunk') {
      if (!pending || pending.ended || !pending.started) return
      if (msg.data) {
        try { pending.res.write(Buffer.from(msg.data, 'base64')) } catch { /* 忽略 */ }
      }
      return
    }
    if (msg.type === 'responseEnd') {
      if (!pending || pending.ended) return
      pending.ended = true
      session.pending.delete(reqId)
      try { pending.res.end() } catch { /* 忽略 */ }
      return
    }
    if (msg.type === 'responseError') {
      if (!pending || pending.ended) return
      pending.ended = true
      session.pending.delete(reqId)
      if (!pending.started) {
        jsonError(pending.req, pending.res, 502, msg.message || '电脑端请求失败')
      } else {
        try { pending.res.end() } catch { /* 忽略 */ }
      }
    }
  })

  ws.on('close', () => {
    if (session && session.agent === ws) {
      session.agent = null
      session.disconnectedAt = Date.now()
      failPending(session, '电脑端中继连接已断开')
      scheduleCleanup(session)
      log('session disconnected', session.id)
    }
  })
}

function preflight(req, res) {
  const headers = Object.assign({}, corsHeaders(req))
  if (headers['Access-Control-Allow-Origin']) {
    headers['Access-Control-Allow-Methods'] = 'GET, POST, PUT, PATCH, DELETE, OPTIONS'
    headers['Access-Control-Allow-Headers'] = req.headers['access-control-request-headers'] || '*'
    headers['Access-Control-Max-Age'] = '3600'
  }
  try {
    res.writeHead(204, headers)
    res.end()
  } catch { /* 忽略 */ }
}

function handleHttp(req, res) {
  if (req.method === 'OPTIONS') {
    preflight(req, res)
    return
  }
  let u
  try { u = new URL(req.url, 'http://relay.local') } catch { jsonError(req, res, 400, '请求地址无效'); return }
  const parts = u.pathname.split('/').filter((x) => x.length > 0)
  if (parts[0] !== 'relay' || parts.length < 3) {
    jsonError(req, res, 404, '中继地址无效')
    return
  }
  let sid, secret
  try {
    sid = decodeURIComponent(parts[1])
    secret = decodeURIComponent(parts[2])
  } catch {
    jsonError(req, res, 400, '中继地址无效')
    return
  }
  if (sid === 'agent') {
    jsonError(req, res, 400, '不支持直接访问中继代理通道')
    return
  }
  const session = sessions.get(sid)
  if (!session || !safeEqual(session.secret, secret)) {
    jsonError(req, res, 404, '中继会话不存在或已失效')
    return
  }
  if (!session.agent || session.agent.readyState !== WebSocket.OPEN) {
    jsonError(req, res, 502, '电脑端未连接公网中继')
    return
  }

  const upstreamPath = '/' + parts.slice(3).join('/') + (u.search || '')
  const fwdHeaders = {}
  for (const [k, v] of Object.entries(req.headers)) {
    const lk = k.toLowerCase()
    if (HOP.has(lk) || lk.startsWith('proxy-')) continue
    fwdHeaders[lk] = Array.isArray(v) ? v.join(', ') : String(v)
  }

  const reqId = 'r' + (++seq) + '-' + crypto.randomBytes(3).toString('hex')
  const pending = { reqId, req, res, started: false, ended: false, bytes: 0 }
  session.pending.set(reqId, pending)

  if (!sendAgent(session, { type: 'request', reqId, method: req.method, path: upstreamPath, headers: fwdHeaders })) {
    session.pending.delete(reqId)
    jsonError(req, res, 502, '中继通道不可用')
    return
  }

  const abort = () => {
    if (!session.pending.has(reqId)) return
    session.pending.delete(reqId)
    pending.ended = true
    sendAgent(session, { type: 'abort', reqId })
  }

  req.on('data', (chunk) => {
    if (pending.ended) return
    pending.bytes += chunk.length
    if (pending.bytes > MAX_BODY) {
      abort()
      jsonError(req, res, 413, '请求体超过中继限制')
      try { req.destroy() } catch { /* 忽略 */ }
      return
    }
    if (!sendAgent(session, { type: 'requestChunk', reqId, data: chunk.toString('base64') })) abort()
  })
  req.on('end', () => {
    if (!pending.ended) sendAgent(session, { type: 'requestEnd', reqId })
  })
  req.on('aborted', abort)
  res.on('close', () => {
    if (!pending.ended && !res.writableEnded) abort()
  })
}

const server = http.createServer(handleHttp)
const wss = new WebSocketServer({ noServer: true, maxPayload: 2 * 1024 * 1024 })

server.on('upgrade', (req, socket, head) => {
  let pathname = ''
  try { pathname = new URL(req.url, 'http://relay.local').pathname } catch { /* 忽略 */ }
  if (pathname !== '/relay/agent') {
    socket.destroy()
    return
  }
  wss.handleUpgrade(req, socket, head, (ws) => onAgentConnection(ws))
})

setInterval(() => {
  for (const session of sessions.values()) {
    const ws = session.agent
    if (!ws) continue
    if (ws._alive === false) {
      try { ws.terminate() } catch { /* 忽略 */ }
      continue
    }
    ws._alive = false
    try { ws.ping() } catch { /* 忽略 */ }
  }
}, 20000).unref()

server.listen(PORT, HOST, () => {
  log('relay listening on ' + HOST + ':' + PORT + ' publicBase=' + PUBLIC_BASE)
})
