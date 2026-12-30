import type { CapacitorConfig } from '@capacitor/cli'

const config: CapacitorConfig = {
  appId: 'com.learnassist.app',
  appName: '问渠智学',
  webDir: 'dist-mobile',
  server: {
    // 本地资源页使用 http://localhost（安全上下文），避免 HTTPS 页面请求局域网 HTTP 后端触发混合内容拦截
    androidScheme: 'http',
    cleartext: true,
  },
  android: {
    allowMixedContent: true,
    backgroundColor: '#f7f4ee',
  },
}

export default config
