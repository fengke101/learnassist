'use strict'

const { app, BrowserWindow, Menu, Tray, dialog, ipcMain, nativeImage, session, shell } = require('electron')
const fs = require('node:fs')
const path = require('node:path')

const logger = require('./logger')
const { RuntimeManager } = require('./runtime')
const { LanServiceManager, applyRelayView } = require('./lan-service')
const { RelayClient } = require('./relay-client')

const APP_NAME = 'LearnAssist'

// 便于自动化测试覆盖数据目录；默认 %APPDATA%/LearnAssist
const DATA_DIR = process.env.LA_DESKTOP_DATA_DIR || path.join(app.getPath('appData'), APP_NAME)
const LOGS_DIR = path.join(DATA_DIR, 'logs')

app.setName(APP_NAME)
app.setPath('userData', DATA_DIR)
logger.init(LOGS_DIR)

let mainWindow = null
let lanWindow = null
let tray = null
let runtime = null
let starting = false
let shuttingDown = false
let quitFinished = false
let runtimeReady = false
let currentStatus = { phase: 'init', message: '准备启动…', dataDir: DATA_DIR, logsDir: LOGS_DIR }

const runtimeRoot = app.isPackaged
  ? path.join(process.resourcesPath, 'runtime')
  : path.join(__dirname, '..', 'runtime')

const iconPng = path.join(__dirname, '..', 'assets', 'icon-192.png')
const iconIco = path.join(__dirname, '..', 'assets', 'icon.ico')

const lanService = new LanServiceManager({
  getHttpPort: () => (runtime && runtimeReady && runtime.httpPort ? runtime.httpPort : null),
  logger,
})

const relayClient = new RelayClient({
  getHttpPort: () => (runtime && runtimeReady && runtime.httpPort ? runtime.httpPort : null),
  logger,
})

function isLocalOrigin(rawUrl) {
  try {
    const u = new URL(rawUrl)
    return (u.hostname === '127.0.0.1' || u.hostname === 'localhost') &&
      (u.protocol === 'http:' || u.protocol === 'https:')
  } catch {
    return false
  }
}

function sendStatus(patch) {
  currentStatus = { ...currentStatus, ...patch }
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send('startup:status', currentStatus)
  }
}

function setupSessionHandlers() {
  const ses = session.defaultSession
  const allowedPermissions = ['media', 'clipboard-read', 'clipboard-sanitized-write', 'notifications', 'fullscreen']

  // 本地页面才允许媒体/剪贴板等敏感权限
  ses.setPermissionRequestHandler((webContents, permission, callback, details) => {
    const url = (details && details.requestingUrl) || webContents.getURL()
    callback(isLocalOrigin(url) && allowedPermissions.includes(permission))
  })
  ses.setPermissionCheckHandler((_webContents, permission, requestingOrigin) => {
    return isLocalOrigin(requestingOrigin) && allowedPermissions.includes(permission)
  })

  // 下载：弹出保存对话框（页面导出 CSV/JSON/试卷时使用）
  ses.on('will-download', (_event, item) => {
    try {
      item.setSaveDialogOptions({ title: '保存文件', defaultPath: item.getFilename() })
    } catch (err) {
      logger.warn('设置保存对话框失败：' + err.message)
    }
    logger.info('开始下载：' + item.getFilename())
    item.once('done', (_e, state) => logger.info('下载结束：' + state + '，文件：' + (item.getSavePath() || '(未保存)')))
  })
}

function buildAppMenu() {
  const template = [
    {
      label: '文件',
      submenu: [
        { label: '打开数据目录', click: () => void shell.openPath(DATA_DIR) },
        { label: '打开日志目录', click: () => void shell.openPath(LOGS_DIR) },
        { label: '掌上服务…', click: () => openLanWindow() },
        { type: 'separator' },
        { label: '退出', accelerator: 'Alt+F4', click: () => quitApp() },
      ],
    },
    {
      label: '编辑',
      submenu: [
        { role: 'undo', label: '撤销' },
        { role: 'redo', label: '重做' },
        { type: 'separator' },
        { role: 'cut', label: '剪切' },
        { role: 'copy', label: '复制' },
        { role: 'paste', label: '粘贴' },
        { role: 'selectAll', label: '全选' },
      ],
    },
    {
      label: '视图',
      submenu: [
        { role: 'reload', label: '重新加载' },
        { role: 'forceReload', label: '强制重新加载' },
        { role: 'toggleDevTools', label: '开发者工具' },
        { type: 'separator' },
        { role: 'resetZoom', label: '实际大小' },
        { role: 'zoomIn', label: '放大' },
        { role: 'zoomOut', label: '缩小' },
        { type: 'separator' },
        { role: 'togglefullscreen', label: '切换全屏' },
      ],
    },
    {
      label: '帮助',
      submenu: [
        { label: '关于问渠智学', click: showAbout },
      ],
    },
  ]
  Menu.setApplicationMenu(Menu.buildFromTemplate(template))
}

function showAbout() {
  dialog.showMessageBox({
    type: 'info',
    title: '关于问渠智学',
    message: '问渠智学桌面版',
    detail: [
      '知识可溯源的学伴智能体',
      '版本：' + app.getVersion(),
      'Electron：' + process.versions.electron + '，Chromium：' + process.versions.chrome,
      '数据目录：' + DATA_DIR,
    ].join('\n'),
    buttons: ['确定'],
  }).catch(() => {})
}

function showMainWindow() {
  if (!mainWindow || mainWindow.isDestroyed()) return
  if (mainWindow.isMinimized()) mainWindow.restore()
  mainWindow.show()
  mainWindow.focus()
}

function createTray() {
  try {
    let img = nativeImage.createFromPath(iconPng)
    if (img.isEmpty()) {
      logger.warn('托盘图标为空，跳过系统托盘：' + iconPng)
      return
    }
    img = img.resize({ width: 16, height: 16 })
    tray = new Tray(img)
    tray.setToolTip('问渠智学')
    tray.setContextMenu(Menu.buildFromTemplate([
      { label: '显示主界面', click: showMainWindow },
      { label: '打开数据目录', click: () => void shell.openPath(DATA_DIR) },
      { label: '打开日志目录', click: () => void shell.openPath(LOGS_DIR) },
      { label: '掌上服务…', click: () => openLanWindow() },
      { type: 'separator' },
      { label: '退出', click: quitApp },
    ]))
    tray.on('click', showMainWindow)
  } catch (err) {
    logger.warn('创建托盘失败：' + err.message)
    tray = null
  }
}

function openLanWindow() {
  if (lanWindow && !lanWindow.isDestroyed()) {
    lanWindow.show()
    lanWindow.focus()
    return
  }
  lanWindow = new BrowserWindow({
    width: 600,
    height: 800,
    minWidth: 520,
    minHeight: 640,
    parent: mainWindow || undefined,
    show: false,
    title: '问渠智学 · 掌上服务',
    backgroundColor: '#f7f4ee',
    autoHideMenuBar: true,
    icon: fs.existsSync(iconIco) ? iconIco : (fs.existsSync(iconPng) ? iconPng : undefined),
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      spellcheck: false,
    },
  })
  lanWindow.once('ready-to-show', () => lanWindow.show())
  lanWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('http://') || url.startsWith('https://')) void shell.openExternal(url)
    return { action: 'deny' }
  })
  lanWindow.webContents.on('will-navigate', (event, url) => {
    if (url.startsWith('file://')) return
    event.preventDefault()
    if (url.startsWith('http://') || url.startsWith('https://')) void shell.openExternal(url)
  })
  lanWindow.on('closed', () => { lanWindow = null })
  void lanWindow.loadFile(path.join(__dirname, '..', 'renderer', 'lan.html'))
}

async function lanInvoke(fn) {
  if (!runtimeReady || !runtime || !runtime.httpPort) {
    return { ready: false, error: '应用后端尚未就绪，请稍候' }
  }
  try {
    return await fn()
  } catch (err) {
    logger.warn('掌上服务操作失败：' + (err && err.message ? err.message : err))
    return { ready: true, error: (err && err.message) || String(err) }
  }
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1440,
    height: 920,
    minWidth: 1120,
    minHeight: 720,
    show: false,
    title: '问渠智学',
    backgroundColor: '#f7f4ee',
    icon: fs.existsSync(iconIco) ? iconIco : (fs.existsSync(iconPng) ? iconPng : undefined),
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      spellcheck: false,
    },
  })

  mainWindow.once('ready-to-show', () => mainWindow.show())

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('http://') || url.startsWith('https://')) void shell.openExternal(url)
    return { action: 'deny' }
  })

  mainWindow.webContents.on('will-navigate', (event, url) => {
    if (isLocalOrigin(url)) return
    event.preventDefault()
    if (url.startsWith('http://') || url.startsWith('https://')) void shell.openExternal(url)
  })

  // 关闭窗口时缩到托盘，不退出（真正退出走托盘或菜单）
  mainWindow.on('close', (event) => {
    if (!quitFinished && tray) {
      event.preventDefault()
      mainWindow.hide()
    }
  })

  mainWindow.on('closed', () => {
    mainWindow = null
  })
}

async function startRuntime() {
  if (starting) return
  starting = true
  runtimeReady = false
  try {
    if (!runtime) {
      runtime = new RuntimeManager({ runtimeRoot, dataRoot: DATA_DIR, logger })
      runtime.on('status', (s) => {
        if (!runtimeReady) sendStatus(s)
      })
      runtime.on('backend-exit', async (info) => {
        if (!runtimeReady || shuttingDown) return
        runtimeReady = false
        logger.warn('后端异常退出：' + JSON.stringify(info))
        const choice = await dialog.showMessageBox(mainWindow || undefined, {
          type: 'error',
          title: '问渠智学',
          message: '应用后端进程已退出',
          detail: '可以重启后端继续使用，或退出应用。日志目录：' + LOGS_DIR,
          buttons: ['重启', '退出'],
          defaultId: 0,
          cancelId: 1,
        })
        if (choice.response === 0) void restartRuntime()
        else quitApp()
      })
    }

    if (mainWindow && !mainWindow.isDestroyed()) {
      await mainWindow.loadFile(path.join(__dirname, '..', 'renderer', 'startup.html'))
    }
    sendStatus({ phase: 'check', message: '正在检查运行环境…' })
    const info = await runtime.start()
    runtimeReady = true
    logger.info('运行时启动完成：' + info.url)
    if (mainWindow && !mainWindow.isDestroyed()) {
      await mainWindow.loadURL(info.url)
    }
  } catch (err) {
    logger.error('启动失败：', err)
    // 启动中途失败时不要留下 PostgreSQL/Java 孤儿进程
    if (runtime) {
      try { await runtime.stop() } catch (e) { logger.warn('启动失败后的清理出错：' + e.message) }
    }
    sendStatus({ phase: 'error', message: err.message || String(err) })
  } finally {
    starting = false
  }
}

async function restartRuntime() {
  if (starting) return
  starting = true
  try {
    if (runtime) await runtime.stop().catch((e) => logger.warn('重启前停止运行时失败：' + e.message))
  } finally {
    starting = false
  }
  runtime = null
  runtimeReady = false
  await startRuntime()
}

function quitApp() {
  if (shuttingDown) return
  shuttingDown = true
  if (tray) {
    tray.destroy()
    tray = null
  }
  app.quit()
}

let shutdownStarted = false
let shutdownPromise = null

function shutdownRuntime() {
  if (shutdownPromise) return shutdownPromise
  try { relayClient.stop() } catch { /* 忽略 */ }
  shutdownPromise = (runtime
    ? runtime.stop().catch((err) => logger.error('停止运行时失败：', err))
    : Promise.resolve()
  )
  return shutdownPromise
}

app.on('before-quit', (event) => {
  if (quitFinished) return
  event.preventDefault()
  if (shutdownStarted) return
  shutdownStarted = true
  logger.info('开始退出，正在停止本地运行时…')
  shutdownRuntime().finally(() => {
    quitFinished = true
    app.exit(0)
  })
})

const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {
  app.on('second-instance', () => showMainWindow())

  app.whenReady().then(async () => {
    logger.info('启动桌面壳：version=' + app.getVersion() + ' electron=' + process.versions.electron)
    logger.info('数据目录：' + DATA_DIR + '；运行时目录：' + runtimeRoot)
    setupSessionHandlers()
    buildAppMenu()
    createWindow()
    createTray()

    ipcMain.handle('app:info', () => ({
      name: '问渠智学',
      version: app.getVersion(),
      electron: process.versions.electron,
      chrome: process.versions.chrome,
      dataDir: DATA_DIR,
      logsDir: LOGS_DIR,
      runtimeRoot,
      runtimeReady,
    }))
    ipcMain.handle('app:open-data-dir', () => shell.openPath(DATA_DIR))
    ipcMain.handle('app:open-logs-dir', () => shell.openPath(LOGS_DIR))
    ipcMain.handle('app:open-lan', () => {
      openLanWindow()
      return true
    })
    ipcMain.handle('app:quit', () => quitApp())
    ipcMain.handle('lan:status', (_e, preferredUrl) => lanInvoke(async () =>
      applyRelayView(await lanService.status(preferredUrl), preferredUrl, relayClient.getState())))
    ipcMain.handle('lan:start', (_e, preferredUrl) => lanInvoke(async () => {
      const view = await lanService.start(preferredUrl)
      if (!relayClient.isRunning()) relayClient.start()
      return applyRelayView(view, preferredUrl, relayClient.getState())
    }))
    ipcMain.handle('lan:refresh', () => lanInvoke(async () =>
      applyRelayView(await lanService.refresh(), null, relayClient.getState())))
    ipcMain.handle('lan:stop', () => lanInvoke(async () => {
      relayClient.stop()
      return applyRelayView(await lanService.stop(), null, relayClient.getState())
    }))
    ipcMain.handle('lan:revoke', (_e, deviceId) => lanInvoke(async () =>
      applyRelayView(await lanService.revoke(deviceId), null, relayClient.getState())))
    ipcMain.handle('lan:relay-retry', () => lanInvoke(async () => {
      relayClient.restart()
      return applyRelayView(await lanService.status(null), null, relayClient.getState())
    }))
    ipcMain.handle('startup:get-status', () => currentStatus)
    ipcMain.handle('startup:retry', async () => {
      if (!starting) await restartRuntime()
      return currentStatus
    })

    await startRuntime()

    app.on('activate', () => showMainWindow())
  })

  app.on('window-all-closed', () => {
    if (!tray) app.quit()
  })
}
