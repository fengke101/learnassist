import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'

import App from './App.vue'
import router from './router'
import { useAuthStore } from './stores/auth'
import { isNativeApp } from './api/base'
import './styles/index.scss'

const pinia = createPinia()
const app = createApp(App)

app.use(pinia)
app.use(ElementPlus, { locale: zhCn })

app.config.errorHandler = (err, _instance, info) => {
  console.error('[app error]', info, err)
}

/**
 * PWA：Service Worker 只在 HTTPS（或 localhost）的生产构建下注册。
 * http 访问时浏览器本来就不提供 SW，这里静默跳过（不影响页面功能）。
 */
function registerServiceWorker() {
  // 桌面壳 / 安卓 App 内不注册 Service Worker，避免应用更新后旧缓存干扰
  if (isNativeApp()) return
  if (typeof window !== 'undefined' && 'learnassistDesktop' in window) return
  if (!import.meta.env.PROD) return
  // Service Worker 只在安全上下文可用：线上 https，以及 localhost（本地 vite preview 验证）
  if (!window.isSecureContext) return
  if (!('serviceWorker' in navigator)) return
  // 不能无条件等 load：bootstrap 里有 await 与动态路由，等挂载时 load 可能已经触发过了
  const start = () => {
    navigator.serviceWorker.register('/sw.js').catch((e) => {
      console.warn('[pwa] Service Worker 注册失败：', e)
    })
  }
  if (document.readyState === 'complete') start()
  else window.addEventListener('load', start, { once: true })
}

/**
 * 单机版免登录：挂载前先拿本地账号的 token。
 * 后端没开本地免登录（多用户在线部署）时静默失败，照常走登录页。
 */
async function bootstrap() {
  // 安卓 App 只连接远程/电脑后端，不走本机免登录；桌面/单机保持原有逻辑
  if (!isNativeApp()) {
    try {
      await useAuthStore(pinia).localLogin()
    } catch {
      // 忽略：在线部署或后端未就绪
    }
  }
  // router 装在这里：它在 install 时就会触发首次导航，必须晚于 localLogin，
  // 否则单机版会被登录守卫在拿到 token 前踢到 /login
  app.use(router)
  app.mount('#app')
  registerServiceWorker()
}

void bootstrap()
