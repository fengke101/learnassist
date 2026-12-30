import { getApiBase } from './base'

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
 *
 * <p>跨域由后端 Sa-Token 的 CORS 过滤器统一处理，开发环境默认走 Vite 同源代理，
 * 所以这里不需要单独的 base。真遇到代理把流缓冲掉的环境，再用 VITE_SSE_BASE 直连。
 */

export interface SseHandlers {
  /** 收到一段增量文本 */
  onDelta?: (text: string) => void
  /** 收到 done 事件，payload 已 JSON 解析 */
  onDone?: (payload: unknown) => void
  /** 收到 error 事件 */
  onError?: (message: string) => void
  /** 模型请求调用某个工具，参数是工具名 */
  onTool?: (name: string) => void
  /** 收到 ai 事件（JSON：阶段提示 / 回答计划 / 工具执行完成） */
  onAiEvent?: (payload: unknown) => void
}

const TOKEN_KEY = 'la-token'
// 预生成（提示词优化 + 计划）+ 工具循环会比原来多几次模型调用，默认给 4 分钟
const TIMEOUT_MS = Number(import.meta.env.VITE_SSE_TIMEOUT ?? 240000)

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
  const base = (import.meta.env.VITE_SSE_BASE || getApiBase()).replace(/\/+$/, '')
  const fullUrl = base ? base + url : url

  // 后端 SseEmitter 保活 3 分钟，前端先一步掐断，避免用户对着空白等
  const ac = new AbortController()
  const timer = setTimeout(() => ac.abort(), TIMEOUT_MS)

  let resp: Response
  try {
    resp = await fetch(fullUrl, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(token ? { [TOKEN_KEY]: token } : {}),
      },
      body: JSON.stringify(body),
      signal: ac.signal,
    })
  } catch (e) {
    clearTimeout(timer)
    if (ac.signal.aborted) {
      throw new Error(`生成超时（超过 ${Math.round(TIMEOUT_MS / 1000)} 秒），请稍后重试`)
    }
    throw e
  }

  if (!resp.ok || !resp.body) {
    clearTimeout(timer)
    throw new Error(await describeFailure(resp))
  }

  const reader = resp.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let full = ''

  try {
    // 逐块读，按空行切帧
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break

      buffer += decoder.decode(value, { stream: true })

      // Spring 的 SseEmitter 可能用 \r\n，浏览器原生 EventSource 两种都认，
      // 自己解析就必须都兼容
      let m: RegExpMatchArray | null
      while ((m = buffer.match(/\r?\n\r?\n/)) !== null) {
        const frame = buffer.slice(0, m.index)
        buffer = buffer.slice((m.index ?? 0) + m[0].length)

        const parsed = parseFrame(frame)
        if (!parsed) continue

        if (parsed.event === 'delta') {
          full += parsed.data
          handlers.onDelta?.(parsed.data)
        } else if (parsed.event === 'done') {
          try {
            handlers.onDone?.(JSON.parse(parsed.data))
          } catch {
            handlers.onDone?.(parsed.data)
          }
        } else if (parsed.event === 'tool') {
          handlers.onTool?.(parsed.data)
        } else if (parsed.event === 'ai') {
          try {
            handlers.onAiEvent?.(JSON.parse(parsed.data))
          } catch {
            // 非 JSON 的 ai 事件直接忽略
          }
        } else if (parsed.event === 'error') {
          handlers.onError?.(parsed.data)
          throw new Error(parsed.data || '生成失败')
        }
      }
    }
  } finally {
    clearTimeout(timer)
  }

  return full
}

/** 把失败响应翻译成一句用户能看懂的话 */
async function describeFailure(resp: Response): Promise<string> {
  if (resp.status === 401) {
    return '登录已过期，请重新登录'
  }

  let detail = ''
  try {
    const text = await resp.text()
    if (text) {
      try {
        const json = JSON.parse(text) as { message?: string; error?: string }
        detail = json.message ?? json.error ?? ''
      } catch {
        detail = text.slice(0, 120)
      }
    }
  } catch {
    // 读不出 body 就只报状态码
  }

  return detail ? `流式请求失败：${detail}` : `流式请求失败：HTTP ${resp.status}`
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
