'use strict'

// electron-builder 的 signAndEditExecutable 因环境限制被关闭（无法解压 winCodeSign 中的 macOS 符号链接），
// 这里在打包后调用缓存里的 rcedit 自行写入图标与版本信息。
const fs = require('node:fs')
const path = require('node:path')
const { execFileSync } = require('node:child_process')

module.exports = async function afterPack(context) {
  if (context.electronPlatformName !== 'win32') return
  const projectDir = context.packager.info.projectDir
  const pkg = JSON.parse(fs.readFileSync(path.join(projectDir, 'package.json'), 'utf8'))
  const exe = path.join(context.appOutDir, 'LearnAssist.exe')
  if (!fs.existsSync(exe)) {
    console.warn('[afterPack] 未找到 ' + exe + '，跳过')
    return
  }

  const candidates = [path.join(projectDir, 'scripts', 'tools', 'rcedit-x64.exe')]
  const caches = [
    process.env.ELECTRON_BUILDER_CACHE,
    process.env.LOCALAPPDATA ? path.join(process.env.LOCALAPPDATA, 'electron-builder', 'Cache') : null,
  ].filter(Boolean)
  for (const cache of caches) {
    const dir = path.join(cache, 'winCodeSign')
    try {
      for (const entry of fs.readdirSync(dir)) {
        const p = path.join(dir, entry, 'rcedit-x64.exe')
        if (fs.existsSync(p)) candidates.push(p)
      }
    } catch { /* 目录不存在时忽略 */ }
  }
  const rcedit = candidates.find((p) => fs.existsSync(p))
  if (!rcedit) {
    console.warn('[afterPack] 未找到 rcedit-x64.exe，跳过 exe 图标与版本信息修改')
    return
  }
  const icon = path.join(projectDir, 'build', 'icon.ico')
  const version = pkg.version.includes('.') && pkg.version.split('.').length === 3 ? pkg.version + '.0' : pkg.version
  const args = [
    exe,
    '--set-icon', icon,
    '--set-file-version', version,
    '--set-product-version', version,
    '--set-version-string', 'ProductName', '问渠智学',
    '--set-version-string', 'FileDescription', '问渠智学桌面版',
    '--set-version-string', 'CompanyName', 'LearnAssist',
    '--set-version-string', 'LegalCopyright', 'LearnAssist',
  ]
  execFileSync(rcedit, args, { stdio: 'inherit' })
  console.log('[afterPack] 已写入 exe 图标与版本信息')
}
