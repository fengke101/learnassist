import { http } from '../client'
import { USE_MOCK, mockDelay } from '../config'
import { MOCK_COURSES, MOCK_DOCUMENTS } from '../mock/data'
import type { Course, DocQuery, DocumentItem } from '@/types/models'
import type { PageResult } from '@/types/api'

export const documentApi = {
  /** 文档列表（分页） */
  async list(query: DocQuery = {}): Promise<PageResult<DocumentItem>> {
    if (USE_MOCK) {
      await mockDelay()
      let rows = MOCK_DOCUMENTS
      if (query.keyword) {
        const k = query.keyword.toLowerCase()
        rows = rows.filter((d) => d.title.toLowerCase().includes(k))
      }
      if (query.status) rows = rows.filter((d) => d.status === query.status)
      if (query.type) rows = rows.filter((d) => d.type === query.type)
      const page = query.page ?? 1
      const size = query.size ?? 12
      const start = (page - 1) * size
      return {
        records: rows.slice(start, start + size),
        total: rows.length,
        page,
        size,
      }
    }
    return http.get<PageResult<DocumentItem>>('/api/documents', query as Record<string, unknown>)
  },

  /** 最近打开，用于侧栏 */
  async recent(limit = 6): Promise<DocumentItem[]> {
    if (USE_MOCK) {
      await mockDelay(160)
      return MOCK_DOCUMENTS.slice(0, limit)
    }
    return http.get<DocumentItem[]>('/api/documents/recent', { limit })
  },

  /** 课程列表 */
  async courses(): Promise<Course[]> {
    if (USE_MOCK) {
      await mockDelay(160)
      return MOCK_COURSES
    }
    return http.get<Course[]>('/api/documents/courses')
  },

  /** 单个文档详情 */
  async get(id: number): Promise<DocumentItem> {
    if (USE_MOCK) {
      await mockDelay(160)
      const found = MOCK_DOCUMENTS.find((d) => d.id === id)
      if (!found) throw new Error('文档不存在')
      return found
    }
    return http.get<DocumentItem>(`/api/documents/${id}`)
  },
}
