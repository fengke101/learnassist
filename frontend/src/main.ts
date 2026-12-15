import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'

import App from './App.vue'
import router from './router'
import { useAuthStore } from './stores/auth'
import './styles/index.scss'

const pinia = createPinia()
const app = createApp(App)

app.use(pinia)
app.use(router)
app.use(ElementPlus, { locale: zhCn })

app.config.errorHandler = (err, _instance, info) => {
  console.error('[app error]', info, err)
}

/**
 * 单机版免登录：挂载前先拿本地账号的 token。
 * 后端没开本地免登录（多用户在线部署）时静默失败，照常走登录页。
 */
async function bootstrap() {
  try {
    await useAuthStore(pinia).localLogin()
  } catch {
    // 忽略：在线部署或后端未就绪
  }
  app.mount('#app')
}

void bootstrap()
