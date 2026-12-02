import { http } from '../client'
import { DATA_SOURCE, mockDelay } from '../config'
import { MOCK_CONVERSATIONS, MOCK_MESSAGES } from '../mock/data'
import type { ChatMessage, Conversation } from '@/types/models'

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
