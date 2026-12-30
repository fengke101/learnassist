'use strict'

const bridge = window.learnassistStartup
const loadingEl = document.getElementById('loading')
const errorBoxEl = document.getElementById('error-box')
const statusTextEl = document.getElementById('status-text')
const errorTextEl = document.getElementById('error-text')
const logsDirEl = document.getElementById('logs-dir')
const dataDirEl = document.getElementById('data-dir')

function render(status) {
  if (!status) return
  if (status.logsDir) logsDirEl.textContent = status.logsDir
  if (status.dataDir) dataDirEl.textContent = status.dataDir
  if (status.phase === 'error') {
    loadingEl.hidden = true
    errorBoxEl.hidden = false
    errorTextEl.textContent = status.message || '未知错误'
  } else {
    loadingEl.hidden = false
    errorBoxEl.hidden = true
    if (status.message) statusTextEl.textContent = status.message
  }
}

if (!bridge) {
  loadingEl.hidden = true
  errorBoxEl.hidden = false
  errorTextEl.textContent = '启动页只能由桌面壳加载。'
} else {
  bridge.onStatus(render)
  bridge.getStatus().then(render).catch(() => {})
  document.getElementById('btn-retry').addEventListener('click', async () => {
    loadingEl.hidden = false
    errorBoxEl.hidden = true
    statusTextEl.textContent = '正在重试…'
    try {
      const status = await bridge.retry()
      render(status)
    } catch (err) {
      render({ phase: 'error', message: String(err && err.message ? err.message : err) })
    }
  })
  document.getElementById('btn-logs').addEventListener('click', () => { void bridge.openLogs() })
  document.getElementById('btn-quit').addEventListener('click', () => { void bridge.quit() })
}
