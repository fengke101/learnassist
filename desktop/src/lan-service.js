'use strict'

const dgram = require('node:dgram')
const http = require('node:http')
const os = require('node:os')
const qrcode = require('qrcode-generator')

function privateRank(ip) {
  if (/^192\.168\./.test(ip)) return 3
  if (/^10\./.test(ip)) return 2
  if (/^172\.(1[6-9]|2\d|3[01])\./.test(ip)) return 1
  return 0
}

function isVirtualIface(name) {
  return /VMware|VirtualBox|vEthernet|Hyper-V|WSL|Docker|Tailscale|ZeroTier|VPN|TAP|Npcap|Loopback|Bridge/i.test(name || '')
}

function ifaceScore(name) {
  let s = 0
  if (isVirtualIface(name)) s -= 1000
  if (/Wi-?Fi|WLAN|Wireless|无线|Ethernet|以太网/i.test(name || '')) s += 30
  return s
}

function getOutboundIp() {
  return new Promise((resolve) => {
    const sock = dgram.createSocket('udp4')
    let done = false
    const finish = (ip) => {
      if (done) return
      done = true
      try { sock.close() } catch { /* 忽略 */ }
      resolve(ip || '')
    }
    sock.on('error', () => finish(''))
    try {
      sock.connect(53, '8.8.8.8', () => {
        try { finish(sock.address().address) } catch { finish('') }
      })
    } catch {
      finish('')
    }
    setTimeout(() => finish(''), 1200).unref()
  })
}

function listLanAddresses(httpPort) {
  const out = []
  const interfaces = os.networkInterfaces()
  for (const [iface, addrs] of Object.entries(interfaces)) {
    for (const a of addrs || []) {
      if (a.family !== 'IPv4' || a.internal) continue
      if (a.address.startsWith('169.254.')) continue
      out.push({ url: 'http://' + a.address + ':' + httpPort, iface, address: a.address, private: privateRank(a.address) > 0, rank: privateRank(a.address) })
    }
  }
  return out.map(({ url, iface, address, private: isPrivate }) => ({ url, iface, address, private: isPrivate }))
}

function addressScore(a, outboundIp) {
  // 虚拟网卡（VMware/WSL/VPN 等）永远排在物理局域网网卡之后；出站地址只在物理网卡中加分
  const outboundBonus = (outboundIp && a.address === outboundIp && !isVirtualIface(a.iface)) ? 50 : 0
  return outboundBonus + ifaceScore(a.iface) + (a.private ? 10 : 0) + a.rank
}

function rankAddresses(list, outboundIp) {
  return list.slice().sort((a, b) => addressScore(b, outboundIp) - addressScore(a, outboundIp))
}

function backendRequest(httpPort, method, path, body) {
  return new Promise((resolve, reject) => {
    const payload = body === undefined ? null : Buffer.from(JSON.stringify(body), 'utf8')
    const headers = { Accept: 'application/json' }
    if (payload) {
      headers['Content-Type'] = 'application/json'
      headers['Content-Length'] = payload.length
    }
    const req = http.request({ host: '127.0.0.1', port: httpPort, method, path, timeout: 8000, headers }, (res) => {
      let raw = ''
      res.setEncoding('utf8')
      res.on('data', (c) => { raw += c })
      res.on('end', () => {
        let json = null
        try { json = JSON.parse(raw) } catch { /* 非 JSON 响应 */ }
        if (res.statusCode !== 200 || !json || json.code !== 0) {
          reject(new Error((json && json.message) || ('本地后端返回 HTTP ' + res.statusCode)))
          return
        }
        resolve(json.data)
      })
    })
    req.on('timeout', () => req.destroy(new Error('请求本地掌上服务超时')))
    req.on('error', (err) => reject(new Error('无法连接本地后端：' + err.message)))
    if (payload) req.write(payload)
    req.end()
  })
}

function qrDataUrl(text) {
  const qr = qrcode(0, 'M')
  qr.addData(text)
  qr.make()
  const svg = qr.createSvgTag({ cellSize: 6, margin: 4, scalable: true })
  return 'data:image/svg+xml;base64,' + Buffer.from(svg, 'utf8').toString('base64')
}

function makePayload(url, code) {
  return 'learnassist://pair?url=' + encodeURIComponent(url)
    + '&code=' + encodeURIComponent(code)
    + '&name=' + encodeURIComponent('问渠智学')
}

/**
 * 组装掌上服务窗口视图。bestUrl 为自动选出的首选地址（默认路由网卡优先，虚拟网卡靠后）。
 */
function buildView(httpPort, status, preferredUrl, bestUrl, detectedInput) {
  const detected = detectedInput || listLanAddresses(httpPort)
  const stored = Array.isArray(status.addresses) ? status.addresses : []
  const ordered = []
  const seen = new Set()
  const add = (url) => {
    if (!url || seen.has(url)) return
    seen.add(url)
    const d = detected.find((x) => x.url === url)
    ordered.push({ url, iface: d ? d.iface : '', private: d ? d.private : true })
  }
  for (const d of detected) add(d.url)
  for (const u of stored) add(u)
  const selectedUrl = preferredUrl || bestUrl || (ordered[0] && ordered[0].url) || ''
  const code = status.code || null
  const qrPayload = code && selectedUrl ? makePayload(selectedUrl, code) : null
  return {
    ready: true,
    enabled: !!status.enabled,
    code,
    codeExpiresAt: status.codeExpiresAt || 0,
    addresses: ordered,
    selectedUrl,
    qrPayload,
    qrDataUrl: qrPayload ? qrDataUrl(qrPayload) : null,
    devices: status.devices || [],
    httpPort,
  }
}

class LanServiceManager {
  constructor({ getHttpPort, logger }) {
    this.getHttpPort = getHttpPort
    this.logger = logger
  }

  port() {
    const p = this.getHttpPort()
    if (!p) throw new Error('应用后端尚未就绪，请稍候')
    return p
  }

  async detect() {
    const p = this.port()
    const outboundIp = await getOutboundIp()
    const detected = rankAddresses(listLanAddresses(p), outboundIp)
    return { p, detected, bestUrl: (detected[0] && detected[0].url) || '' }
  }

  async status(preferredUrl) {
    const { p, detected, bestUrl } = await this.detect()
    const data = await backendRequest(p, 'GET', '/api/lan/status')
    return buildView(p, data, preferredUrl || bestUrl, bestUrl, detected)
  }

  async start(preferredUrl) {
    const { p, detected, bestUrl } = await this.detect()
    const chosen = preferredUrl || bestUrl
    const ordered = []
    if (chosen) ordered.push(chosen)
    for (const d of detected) {
      if (!ordered.includes(d.url)) ordered.push(d.url)
    }
    const data = await backendRequest(p, 'POST', '/api/lan/start', { addresses: ordered.slice(0, 8) })
    return buildView(p, data, chosen, bestUrl, detected)
  }

  async refresh() {
    const { p, detected, bestUrl } = await this.detect()
    const data = await backendRequest(p, 'POST', '/api/lan/refresh', {})
    return buildView(p, data, null, bestUrl, detected)
  }

  async stop() {
    const { p, detected, bestUrl } = await this.detect()
    const data = await backendRequest(p, 'POST', '/api/lan/stop', {})
    return buildView(p, data, null, bestUrl, detected)
  }

  async revoke(deviceId) {
    const { p, detected, bestUrl } = await this.detect()
    const data = await backendRequest(p, 'POST', '/api/lan/devices/' + encodeURIComponent(deviceId) + '/revoke', {})
    return buildView(p, data, null, bestUrl, detected)
  }
}

/**
 * 合并公网中继状态：中继在线时把其公网地址加入候选项并作为默认选择（除非用户明确选了其它地址）。
 */
function applyRelayView(view, preferredUrl, relay) {
  const relayInfo = {
    status: (relay && relay.status) || 'off',
    url: relay && relay.status === 'online' ? relay.url : null,
    error: (relay && relay.error) || null,
  }
  if (!view || !view.ready) return Object.assign({}, view || {}, { relay: relayInfo })
  const online = !!relayInfo.url
  const lastRelayUrl = relay && relay.lastUrl
  const addresses = (view.addresses || []).filter((a) => !lastRelayUrl || a.url !== lastRelayUrl)
  if (online) addresses.unshift({ url: relayInfo.url, iface: '公网中继', private: true })
  let pref = preferredUrl || null
  if (!online && pref && lastRelayUrl && pref === lastRelayUrl) pref = null
  let selectedUrl = pref || (online ? relayInfo.url : null) || view.selectedUrl || ''
  if (!addresses.some((a) => a.url === selectedUrl) && pref !== selectedUrl) {
    selectedUrl = (addresses[0] && addresses[0].url) || ''
  }
  const code = view.code || null
  const qrPayload = code && selectedUrl ? makePayload(selectedUrl, code) : null
  return Object.assign({}, view, {
    addresses,
    selectedUrl,
    qrPayload,
    qrDataUrl: qrPayload ? qrDataUrl(qrPayload) : null,
    relay: relayInfo,
  })
}

module.exports = { LanServiceManager, listLanAddresses, qrDataUrl, makePayload, rankAddresses, applyRelayView }
