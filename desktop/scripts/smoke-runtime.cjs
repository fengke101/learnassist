'use strict'

const path = require('node:path')
const fs = require('node:fs')
const logger = require('../src/logger')
const { RuntimeManager } = require('../src/runtime')

const desktopDir = path.resolve(__dirname, '..')
const runtimeRoot = path.join(desktopDir, 'runtime')
const dataRoot = process.argv[2] && !process.argv[2].startsWith('--')
  ? path.resolve(process.argv[2])
  : process.env.LA_DESKTOP_DATA_DIR || path.join(desktopDir, '..', '..', '_desktop_build', 'smoke-data')

async function main() {
  fs.mkdirSync(path.join(dataRoot, 'logs'), { recursive: true })
  logger.init(path.join(dataRoot, 'logs'))
  const rt = new RuntimeManager({ runtimeRoot, dataRoot, logger })
  rt.on('status', (s) => console.log('STATUS', s.phase, s.message))
  try {
    const info = await rt.start()
    console.log('READY', JSON.stringify(info))
    const health = await fetch(info.url + 'api/health').then((r) => r.text())
    console.log('HEALTH', health.slice(0, 300))
    const loginRes = await fetch(info.url + 'api/auth/local-login', { method: 'POST' })
    const loginText = await loginRes.text()
    console.log('LOCAL_LOGIN', loginRes.status, loginText.slice(0, 260))
    const index = await fetch(info.url).then((r) => r.text())
    console.log('INDEX', index.includes('id="app"') || index.includes('<!doctype'), index.length)
    if (process.argv.includes('--hold')) {
      console.log('HOLDING')
      await new Promise((resolve) => setTimeout(resolve, 90000))
    }
  } catch (err) {
    console.error('SMOKE_FAIL', err && err.message)
    process.exitCode = 1
  } finally {
    await rt.stop().catch((e) => console.error('STOP_FAIL', e.message))
  }
}

void main()
