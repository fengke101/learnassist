'use strict'

const http = require('node:http')
const WebSocket = require('ws')

const DEFAULT_RELAY_WS_URL = 'wss://111.228.17.185:8443/relay/agent'

/**
 * 电脑端公网中继代理：主动连接公网中继的 WSS 通道，把手机经中继转来的请求
 * 转发到本机 127.0.0.1:<httpPort> 的后端（附带 X-Forwarded-For: relay，后端会按非本机请求校验）。
 */
class RelayClient {
  constructor({ getHttpPort, logger }) {
    this.getHttpPort = getHttpPort
    this.logger = logger
    this.wsUrl = process.env.LA_RELAY_WS_URL || DEFAULT_RELAY_WS_URL
    this.shouldRun = false
    this.ws = null
    this.session = null
    this.url = null
    this.lastUrl = null
    this.status = 'off'
    this.error = null
    this.reconnectTimer = null
    this.pingTimer = null
    this.requests = new Map()
  }

  getState() {
    return {
      status: this.status,
      url: this.status === 'online' ? this.url : null,
      lastUrl: this.lastUrl,
      error: this.error,
    }
  }

  isRunning() {
    return this.shouldRun
  }

  start() {
    if (this.shouldRun) {
      if (!this.ws) this.connect()
      return
    }
    this.shouldRun = true
    this.connect()
  }

  stop() {
    this.shouldRun = false
    if (this.reconnectTimer) { clearTimeout(this.reconnectTimer); this.reconnectTimer = null }
    this.stopPing()
    this.failAll('公网中继已关闭')
    if (this.ws) {
      const ws = this.ws
      this.ws = null
      try { ws.close(1000, 'client-stop') } catch { /* 忽略 */ }
    }
    this.session = null
    this.url = null
    this.lastUrl = null
    this.error = null
    this.status = 'off'
  }

  restart() {
    this.stop()
    this.start()
  }

  connect() {
    if (!this.shouldRun) return
    if (this.reconnectTimer) { clearTimeout(this.reconnectTimer); this.reconnectTimer = null }
    this.status = 'connecting'
    this.error = null
    let ws
    try {
      ws = new WebSocket(this.wsUrl, { handshakeTimeout: 15000, perMessageDeflate: false })
    } catch (e) {
      this.error = e.message
      this.scheduleReconnect()
      return
    }
    this.ws = ws
    ws.on('open', () => {
      if (this.ws !== ws) return
      this.send({ type: 'register', resume: this.session || undefined })
      this.startPing()
    })
    ws.on('message', (data) => {
      if (this.ws !== ws) return
      this.onMessage(data)
    })
    ws.on('close', () => {
      if (this.ws !== ws) return
      this.ws = null
      this.stopPing()
      this.failAll('公网中继连接已断开')
      if (!this.shouldRun) {
        this.status = 'off'
        return
      }
      this.status = 'connecting'
      this.error = '连接已断开，正在重连…'
      this.scheduleReconnect()
    })
    ws.on('error', (err) => {
      if (this.ws !== ws) return
      this.error = err.message
      this.logger.warn('公网中继连接错误：' + err.message)
    })
  }

  scheduleReconnect() {
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer)
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null
      if (this.shouldRun) this.connect()
    }, 3000)
  }

  startPing() {
    this.stopPing()
    this.pingTimer = setInterval(() => {
      if (this.ws && this.ws.readyState === WebSocket.OPEN) {
        try { this.ws.ping() } catch { /* 忽略 */ }
      }
    }, 20000)
  }

  stopPing() {
    if (this.pingTimer) { clearInterval(this.pingTimer); this.pingTimer = null }
  }

  send(obj) {
    if (!this.ws || this.ws.readyState !== WebSocket.OPEN) return false
    try {
      this.ws.send(JSON.stringify(obj))
      return true
    } catch {
      return false
    }
  }

  onMessage(raw) {
    let msg
    try { msg = JSON.parse(raw.toString()) } catch { return }
    if (!msg || typeof msg !== 'object') return
    if (msg.type === 'registered') {
      this.session = { sessionId: msg.sessionId, secret: msg.secret }
      this.url = msg.publicUrl
      this.lastUrl = msg.publicUrl
      this.error = null
      this.status = 'online'
      this.logger.info('公网中继已就绪（会话 ' + msg.sessionId + '）')
      return
    }
    if (msg.type === 'request') { this.startLocalRequest(msg); return }
    if (msg.type === 'requestChunk') {
      const item = this.requests.get(msg.reqId)
      if (item && msg.data) {
        try { item.req.write(Buffer.from(msg.data, 'base64')) } catch { /* 忽略 */ }
      }
      return
    }
    if (msg.type === 'requestEnd') {
      const item = this.requests.get(msg.reqId)
      if (item) {
        try { item.req.end() } catch { /* 忽略 */ }
      }
      return
    }
    if (msg.type === 'abort') {
      const item = this.requests.get(msg.reqId)
      if (item) {
        this.requests.delete(msg.reqId)
        try { item.req.destroy() } catch { /* 忽略 */ }
      }
    }
  }

  startLocalRequest(msg) {
    const reqId = msg.reqId
    const port = this.getHttpPort()
    if (!port) {
      this.send({ type: 'responseError', reqId, message: '电脑端后端尚未就绪' })
      return
    }
    const headers = {}
    for (const [k, v] of Object.entries(msg.headers || {})) {
      const lk = k.toLowerCase()
      if (['host', 'connection', 'upgrade', 'proxy-connection', 'accept-encoding', 'content-length',
        'transfer-encoding', 'x-forwarded-for', 'x-real-ip', 'forwarded', 'cf-connecting-ip',
        'cf-ray', 'cf-visitor'].includes(lk)) continue
      headers[k] = v
    }
    // 经中继进入的请求不能按本机请求处理：后端看到回环直连 + 转发头会按外部请求校验
    headers['x-forwarded-for'] = 'relay'
    headers['accept-encoding'] = 'identity'

    let req
    try {
      req = http.request({ host: '127.0.0.1', port, method: msg.method || 'GET', path: msg.path || '/', headers }, (res) => {
        const outHeaders = {}
        for (const [k, v] of Object.entries(res.headers)) {
          const lk = k.toLowerCase()
          if (['connection', 'transfer-encoding', 'content-length', 'keep-alive', 'upgrade'].includes(lk)) continue
          outHeaders[k] = Array.isArray(v) ? v.join(', ') : v
        }
        this.send({ type: 'responseStart', reqId, status: res.statusCode || 502, headers: outHeaders })
        res.on('data', (chunk) => {
          if (!this.send({ type: 'responseChunk', reqId, data: chunk.toString('base64') })) {
            try { res.destroy() } catch { /* 忽略 */ }
          }
        })
        res.on('end', () => {
          this.requests.delete(reqId)
          this.send({ type: 'responseEnd', reqId })
        })
        res.on('error', (err) => {
          this.requests.delete(reqId)
          this.send({ type: 'responseError', reqId, message: err.message })
        })
      })
    } catch (e) {
      this.send({ type: 'responseError', reqId, message: e.message })
      return
    }
    this.requests.set(reqId, { req })
    req.on('error', (err) => {
      if (this.requests.has(reqId)) {
        this.requests.delete(reqId)
        this.send({ type: 'responseError', reqId, message: err.message })
      }
    })
    req.on('close', () => { this.requests.delete(reqId) })
  }

  failAll(reason) {
    for (const [reqId, item] of this.requests) {
      try { item.req.destroy() } catch { /* 忽略 */ }
      this.send({ type: 'responseError', reqId, message: reason })
    }
    this.requests.clear()
  }
}

module.exports = { RelayClient }
