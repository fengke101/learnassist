import { http } from '../client'
import { postStream } from '../sse'
import { DATA_SOURCE, mockDelay, pick } from '../config'
import { MOCK_CONVERSATIONS, MOCK_MESSAGES } from '../mock/data'
import type { ChatMessage, Conversation, HelpLevel } from '@/types/models'

export const conversationApi = {
  async list(): Promise<Conversation[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(180)
      return MOCK_CONVERSATIONS
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<Conversation[]>('/api/conversations')
  },

  async messages(conversationId: number): Promise<ChatMessage[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(200)
      return MOCK_MESSAGES[conversationId] ?? []
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<ChatMessage[]>(`/api/conversations/${conversationId}/messages`)
  },

  /** 发送一条消息，返回助手回复。流式版本后续用 SSE 替换 */
  send(
    conversationId: number,
    content: string,
    helpLevel?: HelpLevel,
    presetId?: number | null,
    endpointId?: number | null,
    modelKey?: string | null,
    thinkingLevel?: string,
  ): Promise<ChatMessage> {
    return pick<ChatMessage>({
      mock: () => ({
        id: Date.now(),
        role: 'ASSISTANT' as const,
        content: `（模拟回复）收到你的问题：${content}`,
        helpLevel: helpLevel ?? 'L2',
        citations: [],
        createdAt: new Date().toISOString(),
      }),
      empty: () => {
        throw new Error('后端尚未就绪，暂时无法回答')
      },
      api: () =>
        http.post<ChatMessage>(`/api/conversations/${conversationId}/messages`, {
          content,
          helpLevel,
          presetId,
          endpointId: endpointId ?? null,
          modelKey: modelKey ?? null,
          thinkingLevel: thinkingLevel ?? null,
        }),
      delay: 700,
    })
  },

  /**
   * 流式发送。逐段回调 onDelta，done 事件返回完整消息。
   *
   * <p>mock / empty 模式没有流，直接走同步接口并把结果一次性回调。
   */
  async sendStream(
    conversationId: number,
    content: string,
    helpLevel: HelpLevel | undefined,
    presetId: number | null | undefined,
    onDelta: (text: string) => void,
    onTool?: (name: string) => void,
    queryVector?: number[],
    onAiEvent?: (ev: unknown) => void,
    endpointId?: number | null,
    modelKey?: string | null,
    thinkingLevel?: string,
  ): Promise<ChatMessage> {
    if (DATA_SOURCE !== 'api') {
      const msg = await conversationApi.send(
        conversationId, content, helpLevel, presetId, endpointId, modelKey, thinkingLevel,
      )
      onDelta(msg.content)
      return msg
    }

    let done: ChatMessage | null = null
    let streamError = ''

    await postStream(
      `/api/conversations/${conversationId}/messages/stream`,
      {
        content,
        helpLevel,
        presetId,
        queryVector,
        endpointId: endpointId ?? null,
        modelKey: modelKey ?? null,
        thinkingLevel: thinkingLevel ?? null,
      },
      {
        onDelta,
        onDone: (payload) => {
          done = payload as ChatMessage
        },
        onError: (m) => {
          streamError = m
        },
        onTool,
        onAiEvent,
      },
    )

    if (streamError) {
      throw new Error(streamError)
    }
    if (!done) {
      throw new Error('流式结束但没有收到完整消息')
    }
    return done
  },

  /** 把一份文档挂到会话上，之后的检索会优先用它 */
  async attach(conversationId: number, documentId: number): Promise<void> {
    if (DATA_SOURCE !== 'api') return
    await http.post<void>(
      `/api/conversations/${conversationId}/attach?documentId=${documentId}`,
    )
  },

  /**
   * 讨一个提示。
   *
   * <p>后端不会落一条「请给我提示」的用户消息——那会污染对话记录，
   * 也会让干预规则把它当成一次真实提问。
   */
  hint(conversationId: number): Promise<ChatMessage> {
    return pick({
      mock: () => {
        throw new Error('后端尚未就绪，暂时无法回答')
      },
      empty: () => {
        throw new Error('后端尚未就绪，暂时无法回答')
      },
      api: () => http.post<ChatMessage>(`/api/conversations/${conversationId}/hint`),
    })
  },

  async create(title?: string): Promise<Conversation> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(160)
      return { id: Date.now(), title: title ?? '新对话', updatedAt: '刚刚', group: 'today' }
    }
    if (DATA_SOURCE === 'empty') {
      return { id: Date.now(), title: title ?? '新对话', updatedAt: '刚刚', group: 'today' }
    }
    return http.post<Conversation>('/api/conversations', { title })
  },
}