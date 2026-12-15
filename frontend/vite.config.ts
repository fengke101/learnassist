import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd())
  return {
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      port: 5273,
      strictPort: true,
      proxy: {
        // 开发环境把 /api 转发到后端，前端不发跨域请求
        '/api': {
          target: env.VITE_PROXY_TARGET || 'http://localhost:9090',
          changeOrigin: true,
          // SSE 必须禁用压缩：http-proxy 在 gzip 下会缓冲整个响应，
          // 流式就变成了「等全部生成完再一次性吐出」，打字机效果全没了
          configure: (proxy) => {
            proxy.on('proxyReq', (proxyReq) => {
              proxyReq.setHeader('Accept-Encoding', 'identity')
            })
            proxy.on('proxyRes', (proxyRes) => {
              proxyRes.headers['cache-control'] = 'no-cache, no-transform'
            })
          },
        },
        // 本地模型权重放后端 data/models（单机版从 9090 的 /models/** 提供，
        // dev 时前端 5273 经这里代理过去）
        '/models': {
          target: env.VITE_PROXY_TARGET || 'http://localhost:9090',
          changeOrigin: true,
        },
        // 浏览器端本地模型（transformers.js）要下载模型权重。
        // hf-mirror 的 307 只允许 huggingface.co 这个源，浏览器直连会被 CORS 拦掉，
        // 所以走同源代理把 CORS 绕开。
        '/hf': {
          target: env.VITE_HF_MIRROR || 'https://hf-mirror.com',
          changeOrigin: true,
          rewrite: (p) => p.replace(/^\/hf/, ''),
          // hf-mirror 先 307 到 /api/resolve-cache/...，那个路径是相对它的根。
          // 浏览器跟随时会把相对路径解析到我们自己域名下的 /api（后端），所以让代理自己跟。
          followRedirects: true,
        },
      },
      watch: {
        // 编辑器/工具写文件时会留下临时目录，watcher 碰到会 EBUSY 崩掉
        ignored: ['**/.*.tmpdir/**', '**/*.tmp', '**/node_modules/**', '**/dist/**'],
      },
    },
    build: {
      target: 'es2020',
      chunkSizeWarningLimit: 800,
      rollupOptions: {
        output: {
          manualChunks: {
            vue: ['vue', 'vue-router', 'pinia'],
            element: ['element-plus'],
          },
        },
      },
    },
  }
})