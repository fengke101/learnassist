import { http } from '../client'
import { USE_MOCK, mockDelay } from '../config'
import { MOCK_CONVERSATIONS, MOCK_MESSAGES } from '../mock/data'
import type { ChatMessage, Conversation } from '@/types/models'

export const conversationApi = {
  /** 会话列表，按今天/昨天/更早分组 */
  async list(): Promise<Conversation[]> {
    if (USE_MOCK) {
      await mockDelay(180)
      return MOCK_CONVERSATIONS
    }
    return http.get<Conversation[]>('/api/conversations')
  },

  /** 某个会话的消息 */
  async messages(conversationId: number): Promise<ChatMessage[]> {
    if (USE_MOCK) {
      await mockDelay(200)
      return MOCK_MESSAGES[conversationId] ?? []
    }
    return http.get<ChatMessage[]>(`/api/conversations/${conversationId}/messages`)
  },

  /** 新建会话 */
  async create(title?: string): Promise<Conversation> {
    if (USE_MOCK) {
      await mockDelay(160)
      return {
        id: Date.now(),
        title: title ?? '新对话',
        updatedAt: '刚刚',
        group: 'today',
      }
    }
    return http.post<Conversation>('/api/conversations', { title })
  },
}
