/**
 * SSE 客户端。
 *
 * <p>不用浏览器原生 EventSource：它只支持 GET，而我们的发送接口是 POST + JSON body。
 * 这里用 fetch + ReadableStream 自己解析 SSE 帧。
 *
 * <p>后端帧格式（SseEmitter.event().name(x).data(y)）：
 * <pre>
 *   event:delta
 *   data:一段文本
 *
 *   event:done
 *   data:{"id":1,...}
 * </pre>
 */

export interface SseHandlers {
  /** 收到一段增量文本 */
  onDelta?: (text: string) => void
  /** 收到 done 事件，payload 已 JSON 解析 */
  onDone?: (payload: unknown) => void
  /** 收到 error 事件 */
  onError?: (message: string) => void
}

const TOKEN_KEY = 'la-token'

/**
 * SSE 请求的 base。
 *
 * <p>为什么单独一个变量：Vite 开发代理会把 SSE 响应截断成单个 chunk
 * （实测 234 字节后流就结束），流式变成「等全部生成完再一次性吐出」。
 * 所以流式请求绕开代理直连后端，普通请求仍走代理。
 * 后端 CORS 允许 http://localhost:*，直连没问题。
 *
 * <p>生产环境留空，走同源。
 */
const SSE_BASE = import.meta.env.VITE_SSE_BASE ?? ''

/**
 * 发起一次流式请求。
 *
 * @returns 完整文本（拼好的增量）
 */
export async function postStream(
  url: string,
  body: unknown,
  handlers: SseHandlers = {},
): Promise<string> {
  const token = localStorage.getItem(TOKEN_KEY) ?? ''

  const fullUrl = SSE_BASE ? SSE_BASE + url : url
  const resp = await fetch(fullUrl, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { [TOKEN_KEY]: token } : {}),
    },
    body: JSON.stringify(body),
  })

  if (!resp.ok || !resp.body) {
    throw new Error(`流式请求失败：HTTP ${resp.status}`)
  }

  const reader = resp.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let full = ''
  let chunks = 0
  let frames = 0

  console.log('[sse] 连接建立', fullUrl, resp.status, resp.headers.get('content-type'))

  // 逐块读，按空行切帧
  for (;;) {
    const { done, value } = await reader.read()
    if (done) {
      console.log('[sse] 流结束 chunks=' + chunks + ' frames=' + frames + ' len=' + full.length)
      break
    }

    chunks++
    buffer += decoder.decode(value, { stream: true })
    if (chunks <= 3) {
      console.log('[sse] chunk#' + chunks + ' 收到 ' + value.length + ' 字节，buffer=' + buffer.length)
    }

    // Spring 的 SseEmitter 可能用 \r\n，浏览器原生 EventSource 两种都认，
    // 自己解析就必须都兼容
    let sep = -1
    let sepLen = 2
    while ((sep = buffer.search(/\r?\n\r?\n/)) >= 0) {
      const m = buffer.match(/\r?\n\r?\n/)
      sepLen = m ? m[0].length : 2
      const frame = buffer.slice(0, sep)
      buffer = buffer.slice(sep + sepLen)
      const parsed = parseFrame(frame)
      if (!parsed) {
        console.log('[sse] 丢弃空帧:', JSON.stringify(frame.slice(0, 80)))
        continue
      }
      frames++
      if (frames <= 3) {
        console.log('[sse] 帧#' + frames + ' event=' + parsed.event + ' data=' + JSON.stringify(parsed.data.slice(0, 60)))
      }

      if (parsed.event === 'delta') {
        full += parsed.data
        handlers.onDelta?.(parsed.data)
      } else if (parsed.event === 'done') {
        try {
          handlers.onDone?.(JSON.parse(parsed.data))
        } catch {
          handlers.onDone?.(parsed.data)
        }
      } else if (parsed.event === 'error') {
        handlers.onError?.(parsed.data)
        throw new Error(parsed.data || '生成失败')
      }
    }
  }

  return full
}

/** 解析一帧：event 行 + 若干 data 行 */
function parseFrame(frame: string): { event: string; data: string } | null {
  let event = 'message'
  const dataLines: string[] = []

  for (const raw of frame.split(/\r?\n/)) {
    const line = raw.trimEnd()
    if (!line || line.startsWith(':')) continue
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).replace(/^ /, ''))
    }
  }

  if (dataLines.length === 0) return null
  return { event, data: dataLines.join('\n') }
}