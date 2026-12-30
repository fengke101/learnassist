'use strict'

const fs = require('node:fs')
const path = require('node:path')

let logFile = null

function pad(n) {
  return String(n).padStart(2, '0')
}

function stamp() {
  const d = new Date()
  return (
    d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' +
    pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds())
  )
}

function init(logDir) {
  fs.mkdirSync(logDir, { recursive: true })
  logFile = path.join(logDir, 'desktop.log')
}

function write(level, args) {
  const text = '[' + stamp() + '] [' + level + '] ' + args.map((a) => {
    if (a instanceof Error) return a.stack || a.message
    if (typeof a === 'string') return a
    try { return JSON.stringify(a) } catch { return String(a) }
  }).join(' ')
  if (level === 'ERROR') console.error(text)
  else console.log(text)
  if (logFile) {
    try { fs.appendFileSync(logFile, text + '\n') } catch { /* 日志写入失败不阻断主流程 */ }
  }
}

module.exports = {
  init,
  info: (...args) => write('INFO', args),
  warn: (...args) => write('WARN', args),
  error: (...args) => write('ERROR', args),
  logFile: () => logFile,
}
