/**
 * 浏览器媒体采集（HTTPS 安全上下文才提供 getUserMedia）。
 *
 * 录音：MediaRecorder 采集 → 解码重采样成 16k 单声道 PCM → WAV。
 *   后端支持的音频格式是 mp3/wav/m4a，而 MediaRecorder 产出的多是 webm/opus，
 *   所以在前端统一转成 WAV —— 后面的上传、本地 Whisper 预转写、证据时间锚点全复用现有链路。
 * 拍照：getUserMedia(video) → 取一帧 → JPEG。
 */

export function canUseMicrophone(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    !!navigator.mediaDevices?.getUserMedia &&
    typeof MediaRecorder !== 'undefined'
  )
}

export function canUseCamera(): boolean {
  return typeof navigator !== 'undefined' && !!navigator.mediaDevices?.getUserMedia
}

function stamp(): string {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return (
    String(d.getFullYear()) +
    p(d.getMonth() + 1) +
    p(d.getDate()) +
    '-' +
    p(d.getHours()) +
    p(d.getMinutes()) +
    p(d.getSeconds())
  )
}

/* ==================== 录音 ==================== */

export interface VoiceRecording {
  /** 已录秒数（弹窗计时用） */
  elapsed(): number
  /** 停止并产出 16k 单声道 WAV 文件 */
  stop(): Promise<File>
  /** 放弃录制（不产出文件） */
  cancel(): void
}

export async function beginVoiceRecording(): Promise<VoiceRecording> {
  const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
  const chunks: Blob[] = []
  const rec = new MediaRecorder(stream)
  rec.ondataavailable = (e) => {
    if (e.data.size) chunks.push(e.data)
  }
  rec.start()
  const startedAt = performance.now()
  let closed = false

  const cleanup = () => {
    stream.getTracks().forEach((t) => t.stop())
  }

  const stop = (): Promise<File> =>
    new Promise((resolve, reject) => {
      if (closed) {
        reject(new Error('录音已结束'))
        return
      }
      rec.onstop = () => {
        closed = true
        cleanup()
        const blob = new Blob(chunks, { type: rec.mimeType || 'audio/webm' })
        recordedToWav(blob)
          .then((wav) => resolve(new File([wav], '录音-' + stamp() + '.wav', { type: 'audio/wav' })))
          .catch((e) => reject(e instanceof Error ? e : new Error('录音转换失败')))
      }
      rec.onerror = () => {
        closed = true
        cleanup()
        reject(new Error('录音失败'))
      }
      rec.stop()
    })

  const cancel = () => {
    if (closed) return
    closed = true
    rec.onstop = null
    try {
      rec.stop()
    } catch {
      /* 已经停了 */
    }
    cleanup()
  }

  return { elapsed: () => (performance.now() - startedAt) / 1000, stop, cancel }
}

/** 浏览器录音（webm/opus / mp4 等）→ 16k 单声道 PCM16 WAV */
async function recordedToWav(blob: Blob): Promise<Blob> {
  const ctx = new AudioContext()
  let decoded: AudioBuffer
  try {
    decoded = await ctx.decodeAudioData(await blob.arrayBuffer())
  } finally {
    await ctx.close().catch(() => undefined)
  }
  const data = decoded.getChannelData(0)
  const targetRate = 16000
  const ratio = decoded.sampleRate / targetRate
  const frames = Math.max(1, Math.floor(data.length / ratio))
  const pcm = new Int16Array(frames)
  for (let i = 0; i < frames; i++) {
    // 线性插值重采样；录音是分钟级，这个计算量可以接受
    const src = i * ratio
    const i0 = Math.floor(src)
    const i1 = Math.min(data.length - 1, i0 + 1)
    const v = data[i0]! + (data[i1]! - data[i0]!) * (src - i0)
    const s = Math.max(-1, Math.min(1, v))
    pcm[i] = s < 0 ? s * 0x8000 : s * 0x7fff
  }
  return encodeWav(pcm, targetRate)
}

function encodeWav(pcm: Int16Array, sampleRate: number): Blob {
  const buf = new ArrayBuffer(44 + pcm.length * 2)
  const view = new DataView(buf)
  const writeStr = (offset: number, s: string) => {
    for (let i = 0; i < s.length; i++) view.setUint8(offset + i, s.charCodeAt(i))
  }
  writeStr(0, 'RIFF')
  view.setUint32(4, 36 + pcm.length * 2, true)
  writeStr(8, 'WAVE')
  writeStr(12, 'fmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true) // PCM
  view.setUint16(22, 1, true) // 单声道
  view.setUint32(24, sampleRate, true)
  view.setUint32(28, sampleRate * 2, true)
  view.setUint16(32, 2, true)
  view.setUint16(34, 16, true)
  writeStr(36, 'data')
  view.setUint32(40, pcm.length * 2, true)
  new Int16Array(buf, 44).set(pcm)
  return new Blob([buf], { type: 'audio/wav' })
}

/* ==================== 拍照 ==================== */

export interface CameraSession {
  /** 取一帧为 JPEG 文件 */
  capture(): Promise<File>
  /** 关摄像头 */
  stop(): void
}

export async function beginCamera(video: HTMLVideoElement): Promise<CameraSession> {
  const stream = await navigator.mediaDevices.getUserMedia({
    video: { facingMode: 'environment', width: { ideal: 1600 }, height: { ideal: 1200 } },
    audio: false,
  })
  video.srcObject = stream
  video.muted = true
  video.playsInline = true
  await video.play()

  const stop = () => {
    stream.getTracks().forEach((t) => t.stop())
    video.srcObject = null
  }

  const capture = (): Promise<File> =>
    new Promise((resolve, reject) => {
      const w = video.videoWidth || 1280
      const h = video.videoHeight || 720
      const canvas = document.createElement('canvas')
      canvas.width = w
      canvas.height = h
      const ctx = canvas.getContext('2d')
      if (!ctx) {
        reject(new Error('浏览器不支持 Canvas'))
        return
      }
      ctx.drawImage(video, 0, 0, w, h)
      canvas.toBlob(
        (blob) => {
          if (!blob) {
            reject(new Error('拍照失败'))
            return
          }
          resolve(new File([blob], '拍照-' + stamp() + '.jpg', { type: 'image/jpeg' }))
        },
        'image/jpeg',
        0.9,
      )
    })

  return { capture, stop }
}
