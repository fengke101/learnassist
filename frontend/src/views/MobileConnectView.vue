<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Camera, CameraResultType, CameraSource } from '@capacitor/camera'
import { Capacitor } from '@capacitor/core'
import jsQR from 'jsqr'
import { getApiBase, getStoredServer, isNativeApp, normalizeBase, PUBLIC_SERVER, resetServerBase, setServerBase } from '@/api/base'
import { useAuthStore } from '@/stores/auth'
import { errorText, toast } from '@/utils/feedback'

const router = useRouter()
const auth = useAuthStore()
const native = isNativeApp()
const busy = ref(false)
const error = ref('')
const manualUrl = ref(getApiBase() || PUBLIC_SERVER)
const manualCode = ref('')
const currentServer = computed(() => getApiBase() || '(当前站点)')
const storedServer = ref(getStoredServer())

function setErr(e: unknown) {
  error.value = errorText(e)
}

async function fetchTimeout(url: string, init: RequestInit = {}, ms = 10000): Promise<Response> {
  const ac = new AbortController()
  const timer = setTimeout(() => ac.abort(), ms)
  try {
    return await fetch(url, { ...init, signal: ac.signal })
  } finally {
    clearTimeout(timer)
  }
}

async function checkHealth(base: string) {
  let res: Response
  try {
    res = await fetchTimeout(base + '/api/health', {}, 8000)
  } catch {
    throw new Error('无法连接该地址：请确认手机与电脑在同一 Wi-Fi（或热点），且电脑端已开启掌上服务')
  }
  if (!res.ok) throw new Error('服务器无响应（HTTP ' + res.status + '）')
  const json = await res.json().catch(() => null)
  if (!json || json.code !== 0) throw new Error((json && json.message) || '这不是一个可用的问渠智学服务')
}

function parsePairPayload(text: string): { url: string; code: string } {
  let url = ''
  let code = ''
  try {
    const u = new URL((text || '').trim())
    const protocol = u.protocol.toLowerCase()
    if (protocol === 'learnassist:') {
      // 旧版 Android WebView（如 Chrome 91）解析自定义 scheme 时 hostname 为空、路径为 //pair
      const targetPart = (u.hostname || u.pathname.replace(/^\/+/, '').split('/')[0] || '').toLowerCase()
      if (targetPart === 'pair') {
        url = u.searchParams.get('url') || ''
        code = u.searchParams.get('code') || ''
      }
    } else if (protocol === 'http:' || protocol === 'https:') {
      url = u.origin
      code = u.searchParams.get('code') || ''
    }
  } catch {
    /* 非法内容 */
  }
  if (!url || !code) throw new Error('这不是「问渠智学」电脑端的连接二维码')
  return { url: normalizeBase(url), code: code.trim().toUpperCase() }
}

async function pairWith(rawUrl: string, rawCode: string) {
  const base = normalizeBase(rawUrl)
  if (!base || !/^https?:\/\//i.test(base)) throw new Error('请填写正确的服务器地址')
  const code = (rawCode || '').trim().toUpperCase()
  if (!/^[A-Z2-9]{6}$/.test(code)) throw new Error('请输入 6 位配对码（电脑端掌上服务窗口显示）')
  await checkHealth(base)
  const res = await fetchTimeout(base + '/api/lan/pair', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      code,
      deviceName: Capacitor.getPlatform() === 'android' ? 'Android 手机' : '手机',
    }),
  })
  const json = await res.json().catch(() => null)
  if (!res.ok || !json || json.code !== 0 || !json.data) {
    throw new Error((json && json.message) || '配对失败（HTTP ' + res.status + '）')
  }
  setServerBase(base)
  auth.applySession({ accessToken: json.data.accessToken, user: json.data.user })
  toast.success('已连接电脑')
  void router.replace('/')
}

async function decodeQr(base64: string, format?: string): Promise<string> {
  const mime = format ? 'image/' + format : 'image/jpeg'
  const bin = atob(base64)
  const bytes = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i)
  const blob = new Blob([bytes], { type: mime })
  const bitmap = await createImageBitmap(blob)
  const scale = Math.min(1, 1400 / Math.max(bitmap.width, bitmap.height))
  const w = Math.max(1, Math.round(bitmap.width * scale))
  const h = Math.max(1, Math.round(bitmap.height * scale))
  const canvas = document.createElement('canvas')
  canvas.width = w
  canvas.height = h
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('当前环境无法解码二维码')
  ctx.drawImage(bitmap, 0, 0, w, h)
  const img = ctx.getImageData(0, 0, w, h)
  const result = jsQR(img.data, w, h)
  if (!result || !result.data) throw new Error('没有识别到二维码，请靠近二维码重试')
  return result.data
}

async function scanFrom(source: CameraSource) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    const photo = await Camera.getPhoto({
      quality: 90,
      resultType: CameraResultType.Base64,
      source,
      correctOrientation: true,
    })
    if (!photo.base64String) throw new Error('未获取到照片')
    const text = await decodeQr(photo.base64String, photo.format)
    const payload = parsePairPayload(text)
    manualUrl.value = payload.url
    manualCode.value = payload.code
    await pairWith(payload.url, payload.code)
  } catch (e) {
    setErr(e)
  } finally {
    busy.value = false
  }
}

function scan() {
  void scanFrom(CameraSource.Camera)
}

function scanFromGallery() {
  void scanFrom(CameraSource.Photos)
}

async function connectManual() {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    await pairWith(manualUrl.value, manualCode.value)
  } catch (e) {
    setErr(e)
  } finally {
    busy.value = false
  }
}

function switchToPublic() {
  resetServerBase()
  try {
    localStorage.removeItem('la-token')
    localStorage.removeItem('la-user')
  } catch {
    /* 忽略 */
  }
  window.location.assign('/login')
}

function openLogin() {
  void router.push('/login')
}
</script>

<template>
  <div class="connect">
    <header class="connect__head">
      <div class="connect__brand">问渠智学</div>
      <h1>连接服务器</h1>
      <p>使用公网服务，或扫码连接同一 Wi-Fi 下的电脑（掌上服务）。</p>
    </header>

    <main class="connect__panel">
      <section class="card">
        <div class="label">当前服务器</div>
        <div class="server">{{ currentServer }}</div>
        <div class="hint">{{ storedServer ? '已连接自定义服务器（电脑）' : '默认使用公网服务' }}</div>
      </section>

      <section class="card">
        <div class="card__title">扫码连接电脑</div>
        <p class="hint">在电脑端打开「问渠智学」→ 掌上服务 → 开启后显示二维码。请让手机与电脑连接同一 Wi-Fi（或热点）。</p>
        <div class="actions">
          <button class="btn btn--primary" :disabled="busy || !native" @click="scan">
            {{ busy ? '处理中…' : '扫码连接电脑' }}
          </button>
          <button class="btn" :disabled="busy || !native" @click="scanFromGallery">从相册选二维码</button>
        </div>
        <p v-if="!native" class="hint hint--small">浏览器预览环境无法调用原生相机；请在安卓 App 内扫码或从相册选择，也可使用下方手动连接。</p>
      </section>

      <section class="card">
        <div class="card__title">手动连接</div>
        <label class="field">
          <span>服务器地址</span>
          <input v-model="manualUrl" class="input" placeholder="http://192.168.1.23:19090" />
        </label>
        <label class="field">
          <span>配对码（6 位）</span>
          <input v-model="manualCode" class="input code-input" maxlength="6" placeholder="例如 AB3K7P" />
        </label>
        <button class="btn btn--primary" :disabled="busy" @click="connectManual">
          {{ busy ? '连接中…' : '连接并配对' }}
        </button>
      </section>

      <section class="card">
        <div class="card__title">使用公网服务</div>
        <p class="hint">切换回公网服务器，使用账号密码登录。</p>
        <div class="actions">
          <button class="btn" :disabled="busy" @click="switchToPublic">切换到公网服务并重新登录</button>
          <button class="btn" :disabled="busy" @click="openLogin">返回登录页</button>
        </div>
      </section>

      <p v-if="error" class="error">{{ error }}</p>
    </main>
  </div>
</template>

<style scoped lang="scss">
.connect {
  min-height: 100vh;
  background: #f7f4ee;
  color: #2c2a26;
  padding: 22px 16px 36px;
}
.connect__head {
  max-width: 560px;
  margin: 0 auto 12px;
}
.connect__brand {
  display: inline-block;
  font-weight: 700;
  letter-spacing: 1px;
  color: #a8352e;
  margin-bottom: 8px;
}
h1 {
  font-size: 22px;
  margin: 0 0 6px;
}
.connect__head p {
  margin: 0;
  color: #7a7368;
  font-size: 13px;
  line-height: 1.7;
}
.connect__panel {
  max-width: 560px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.card {
  background: #fff;
  border: 1px solid #e6e0d6;
  border-radius: 12px;
  padding: 14px 16px;
}
.label {
  font-size: 12px;
  color: #7a7368;
  margin-bottom: 4px;
}
.server {
  font-size: 13px;
  word-break: break-all;
  margin-bottom: 4px;
}
.card__title {
  font-weight: 600;
  margin-bottom: 6px;
}
.hint {
  margin: 4px 0 10px;
  color: #7a7368;
  font-size: 12px;
  line-height: 1.7;
}
.hint--small {
  margin-top: 8px;
}
.field {
  display: block;
  margin-bottom: 10px;
}
.field span {
  display: block;
  font-size: 12px;
  color: #7a7368;
  margin-bottom: 4px;
}
.input {
  width: 100%;
  box-sizing: border-box;
  padding: 9px 10px;
  border: 1px solid #d8d0c3;
  border-radius: 8px;
  background: #fff;
  font-size: 14px;
  color: #2c2a26;
  outline: none;
}
.input:focus {
  border-color: #a8352e;
}
.code-input {
  letter-spacing: 4px;
  text-transform: uppercase;
  font-family: Consolas, 'Courier New', monospace;
}
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 40px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid #d8d0c3;
  background: #fff;
  color: #3a352e;
  font-size: 14px;
  font-family: inherit;
  cursor: pointer;
}
.btn:disabled {
  opacity: 0.55;
  cursor: default;
}
.btn--primary {
  width: 100%;
  background: #a8352e;
  border-color: #a8352e;
  color: #fff;
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.actions .btn {
  flex: 1;
  min-width: 130px;
}
.actions .btn--primary {
  width: auto;
}
.error {
  margin: 4px 0 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fdecea;
  border: 1px solid #f3c9c4;
  color: #a8352e;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
}
</style>
