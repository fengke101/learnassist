'use strict'

const { contextBridge, ipcRenderer } = require('electron')

// 业务页面通过此对象识别桌面壳（用于跳过 Service Worker 等）
contextBridge.exposeInMainWorld('learnassistDesktop', {
  isDesktop: true,
  platform: process.platform,
  versions: {
    electron: process.versions.electron,
    chrome: process.versions.chrome,
    node: process.versions.node,
  },
  getAppInfo: () => ipcRenderer.invoke('app:info'),
  openDataDir: () => ipcRenderer.invoke('app:open-data-dir'),
  openLogsDir: () => ipcRenderer.invoke('app:open-logs-dir'),
  openLanService: () => ipcRenderer.invoke('app:open-lan'),
})

// 启动页专用通道
contextBridge.exposeInMainWorld('learnassistStartup', {
  onStatus: (cb) => {
    const handler = (_event, data) => cb(data)
    ipcRenderer.on('startup:status', handler)
    return () => ipcRenderer.removeListener('startup:status', handler)
  },
  getStatus: () => ipcRenderer.invoke('startup:get-status'),
  retry: () => ipcRenderer.invoke('startup:retry'),
  openLogs: () => ipcRenderer.invoke('app:open-logs-dir'),
  quit: () => ipcRenderer.invoke('app:quit'),
})

// 掌上服务窗口专用通道
contextBridge.exposeInMainWorld('learnassistLan', {
  status: (preferredUrl) => ipcRenderer.invoke('lan:status', preferredUrl || null),
  start: (preferredUrl) => ipcRenderer.invoke('lan:start', preferredUrl || null),
  refresh: () => ipcRenderer.invoke('lan:refresh'),
  stop: () => ipcRenderer.invoke('lan:stop'),
  revoke: (deviceId) => ipcRenderer.invoke('lan:revoke', deviceId),
  relayRetry: () => ipcRenderer.invoke('lan:relay-retry'),
})
