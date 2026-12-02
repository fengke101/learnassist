import { http } from '../client'
import { DATA_SOURCE, mockDelay } from '../config'
import { MOCK_COURSES, MOCK_DOCUMENTS } from '../mock/data'
import type { Course, DocQuery, DocumentItem } from '@/types/models'
import type { PageResult } from '@/types/api'

export const documentApi = {
  async list(query: DocQuery = {}): Promise<PageResult<DocumentItem>> {
    const page = query.page ?? 1
    const size = query.size ?? 12

    if (DATA_SOURCE === 'mock') {
      await mockDelay()
      let rows = MOCK_DOCUMENTS
      if (query.keyword) {
        const k = query.keyword.toLowerCase()
        rows = rows.filter((d) => d.title.toLowerCase().includes(k))
      }
      if (query.status) rows = rows.filter((d) => d.status === query.status)
      if (query.type) rows = rows.filter((d) => d.type === query.type)
      const start = (page - 1) * size
      return { records: rows.slice(start, start + size), total: rows.length, page, size }
    }

    if (DATA_SOURCE === 'empty') {
      return { records: [], total: 0, page, size }
    }

    return http.get<PageResult<DocumentItem>>('/api/documents', query as Record<string, unknown>)
  },

  async recent(limit = 6): Promise<DocumentItem[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(160)
      return MOCK_DOCUMENTS.slice(0, limit)
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<DocumentItem[]>('/api/documents/recent', { limit })
  },

  async courses(): Promise<Course[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(160)
      return MOCK_COURSES
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<Course[]>('/api/documents/courses')
  },

  async get(id: number): Promise<DocumentItem> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(160)
      const found = MOCK_DOCUMENTS.find((d) => d.id === id)
      if (!found) throw new Error('文档不存在')
      return found
    }
    if (DATA_SOURCE === 'empty') throw new Error('文档不存在')
    return http.get<DocumentItem>(`/api/documents/${id}`)
  },
}
