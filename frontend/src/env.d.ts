/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE: string
  readonly VITE_PROXY_TARGET: string
  /** mock | empty | api */
  readonly VITE_DATA_SOURCE: string
  readonly VITE_APP_TITLE: string
  readonly VITE_SSE_TIMEOUT: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

interface LearnAssistDesktopBridge {
  isDesktop: boolean
  platform: string
  versions: { electron: string; chrome: string; node: string }
  getAppInfo: () => Promise<Record<string, unknown>>
  openDataDir: () => Promise<string>
  openLogsDir: () => Promise<string>
}

interface Window {
  learnassistDesktop?: LearnAssistDesktopBridge
}

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<Record<string, unknown>, Record<string, unknown>, unknown>
  export default component
}
