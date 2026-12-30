'use strict'

const api = window.learnassistLan
const $ = (id) => document.getElementById(id)

let view = null
let selectedUrl = null
let userPicked = false
let lastRelayUrl = null
let relayRefreshScheduled = false
let busy = false
let errorText = ''

function showError(msg) {
  errorText = msg || ''
  const el = $('error')
  if (!errorText) { el.hidden = true; el.textContent = ''; return }
  el.hidden = false
  el.textContent = errorText
}

function apply(v) {
  if (!v) return
  if (v.error) {
    showError(v.error)
    if (!v.ready) return
  }
  if (!v.ready) {
    showError(v.error || '正在等待应用后端就绪…')
    return
  }
  showError(v.error || '')
  view = v
  const list = v.addresses || []
  if (!v.enabled) {
    userPicked = false
    selectedUrl = null
  } else {
    if (v.relay && v.relay.url) lastRelayUrl = v.relay.url
    const relayOffline = !v.relay || v.relay.status !== 'online'
    if (selectedUrl && lastRelayUrl && selectedUrl === lastRelayUrl && relayOffline) {
      userPicked = false
      selectedUrl = null
    }
    if (!userPicked && v.selectedUrl) selectedUrl = v.selectedUrl
    if (!userPicked && selectedUrl && !list.some((a) => a.url === selectedUrl)) {
      selectedUrl = v.selectedUrl || ((list[0] && list[0].url) || '')
    }
  }
  render()
  if (v.enabled && v.relay && v.relay.status === 'connecting' && !relayRefreshScheduled) {
    relayRefreshScheduled = true
    window.setTimeout(() => {
      relayRefreshScheduled = false
      if (!busy) pull()
    }, 1500)
  }
}

function fmtTime(ms) {
  if (!ms) return '-'
  const d = new Date(ms)
  const pad = (n) => String(n).padStart(2, '0')
  return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes())
}

function renderDevices() {
  const ul = $('devices')
  const list = view.devices || []
  $('device-count').textContent = String(list.length)
  ul.innerHTML = ''
  if (list.length === 0) {
    const li = document.createElement('li')
    li.className = 'empty'
    li.textContent = '还没有手机连接'
    ul.appendChild(li)
    return
  }
  for (const d of list) {
    const li = document.createElement('li')
    const left = document.createElement('div')
    const name = document.createElement('div')
    name.className = 'dev-name'
    name.textContent = d.name || '手机'
    const meta = document.createElement('div')
    meta.className = 'dev-meta'
    meta.textContent = (d.ip ? d.ip + ' · ' : '') + '配对于 ' + fmtTime(d.pairedAt)
    left.appendChild(name)
    left.appendChild(meta)
    const btn = document.createElement('button')
    btn.type = 'button'
    btn.className = 'danger'
    btn.textContent = '断开'
    btn.addEventListener('click', () => withBusy(() => api.revoke(d.id)).then(apply))
    li.appendChild(left)
    li.appendChild(btn)
    ul.appendChild(li)
  }
}

function render() {
  const enabled = !!view.enabled
  const badge = $('state-badge')
  badge.textContent = enabled ? '已开启' : '未开启'
  badge.className = 'badge ' + (enabled ? 'badge--on' : 'badge--off')
  $('off-panel').hidden = enabled
  $('on-panel').hidden = !enabled
  if (!enabled) return

  const relay = view.relay || { status: 'off', url: null, error: null }
  const relayBadge = $('relay-badge')
  const relayText = relay.status === 'online' ? '已就绪' : relay.status === 'connecting' ? '连接中…' : relay.status === 'error' ? '连接失败' : '未连接'
  relayBadge.textContent = relayText
  relayBadge.className = 'badge ' + (relay.status === 'online' ? 'badge--on' : relay.status === 'error' ? 'badge--warn' : 'badge--off')
  $('relay-url').textContent = relay.url || (relay.status === 'error' ? (relay.error || '连接失败') : relay.status === 'connecting' ? '连接中…' : '开启掌上服务后自动连接')

  const select = $('addr-select')
  select.innerHTML = ''
  const options = (view.addresses || []).slice()
  if (selectedUrl && !options.some((a) => a.url === selectedUrl)) {
    const label = (lastRelayUrl && selectedUrl === lastRelayUrl) ? '公网中继' : '公网通道'
    options.unshift({ url: selectedUrl, iface: label })
  }
  for (const a of options) {
    const opt = document.createElement('option')
    opt.value = a.url
    opt.textContent = a.url + (a.iface ? '（' + a.iface + '）' : '')
    if (a.url === selectedUrl) opt.selected = true
    select.appendChild(opt)
  }
  if (options.length === 0) {
    const opt = document.createElement('option')
    opt.value = ''
    opt.textContent = '未检测到可用地址'
    select.appendChild(opt)
  }

  const hasCode = !!view.code && view.codeExpiresAt > Date.now()
  const img = $('qr-img')
  const empty = $('qr-empty')
  if (hasCode && view.qrDataUrl) {
    img.src = view.qrDataUrl
    img.hidden = false
    empty.hidden = true
    $('pair-code').textContent = view.code
  } else {
    img.hidden = true
    img.removeAttribute('src')
    empty.hidden = false
    empty.textContent = view.code ? '二维码已过期，请点击「刷新二维码」' : '二维码已使用，点击「刷新二维码」连接其他设备'
    $('pair-code').textContent = '------'
  }
  renderDevices()
  updateCountdown()
}

function updateCountdown() {
  if (!view || !view.enabled) return
  const note = $('code-note')
  const cd = $('countdown')
  if (!view.code || !view.codeExpiresAt) {
    cd.textContent = '二维码已失效'
    note.textContent = (view.devices || []).length > 0 ? '已有设备连接成功；再连新设备请刷新二维码' : '请点击「刷新二维码」'
    return
  }
  const left = view.codeExpiresAt - Date.now()
  if (left <= 0) {
    cd.textContent = '有效期 00:00'
    note.textContent = '二维码已过期，请刷新'
    if ($('qr-img').hidden === false) {
      $('qr-img').hidden = true
      $('qr-empty').hidden = false
      $('qr-empty').textContent = '二维码已过期，请点击「刷新二维码」'
    }
    return
  }
  const total = Math.ceil(left / 1000)
  cd.textContent = '有效期 ' + String(Math.floor(total / 60)).padStart(2, '0') + ':' + String(total % 60).padStart(2, '0')
  note.textContent = ''
}

async function withBusy(fn) {
  if (busy) return null
  busy = true
  setButtonsDisabled(true)
  try {
    return await fn()
  } catch (e) {
    showError(e && e.message ? e.message : String(e))
    return null
  } finally {
    busy = false
    setButtonsDisabled(false)
  }
}

function setButtonsDisabled(disabled) {
  for (const id of ['btn-start', 'btn-refresh', 'btn-stop', 'addr-select', 'btn-relay-retry']) {
    const el = $(id)
    if (el) el.disabled = disabled
  }
}

async function pull() {
  if (busy) return
  try {
    const v = await api.status(userPicked ? selectedUrl : null)
    apply(v)
  } catch (e) {
    showError(e && e.message ? e.message : String(e))
  }
}

function bind() {
  $('btn-start').addEventListener('click', () => {
    userPicked = false
    selectedUrl = null
    withBusy(() => api.start(null)).then((v) => { if (v) apply(v) })
  })
  $('btn-refresh').addEventListener('click', async () => {
    const v = await withBusy(() => api.refresh())
    if (!v) return
    if (userPicked && selectedUrl && v.selectedUrl !== selectedUrl) {
      const v2 = await withBusy(() => api.status(selectedUrl))
      apply(v2 || v)
    } else {
      apply(v)
    }
  })
  $('btn-stop').addEventListener('click', () => {
    userPicked = false
    withBusy(() => api.stop()).then((v) => { if (v) apply(v) })
  })
  $('addr-select').addEventListener('change', (e) => {
    userPicked = true
    selectedUrl = e.target.value || null
    pull()
  })
  $('btn-use-public').addEventListener('click', () => {
    const raw = $('public-url').value.trim()
    if (!/^https?:\/\//i.test(raw)) {
      showError('请输入以 http:// 或 https:// 开头的公网地址')
      return
    }
    userPicked = true
    selectedUrl = raw.replace(/\/+$/, '')
    showError('')
    pull()
  })
  $('btn-relay-retry').addEventListener('click', async () => {
    userPicked = false
    selectedUrl = null
    const v = await withBusy(() => api.relayRetry())
    if (v) apply(v)
  })
}

bind()
pull()
setInterval(() => { updateCountdown() }, 500)
setInterval(() => { pull() }, 4000)
