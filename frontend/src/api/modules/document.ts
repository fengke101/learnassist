import { http } from '../client'
import { DATA_SOURCE, pick } from '../config'
import { MOCK_COURSES, MOCK_DOCUMENTS } from '../mock/data'
import { MOCK_CONTENTS } from '../mock/content'
import type {
  Course,
  CreateDocumentResult,
  DocQuery,
  DocumentContent,
  DocumentItem,
  UploadOptions,
} from '@/types/models'
import type { PageResult } from '@/types/api'

/**
 * mock 模式的收藏顺序（最近的在前）。
 * 走真实接口后收藏状态由后端算，这里只服务演示数据。
 */
const mockFavorites: number[] = []

function filterMock(query: DocQuery): PageResult<DocumentItem> {
  const page = query.page ?? 1
  const size = query.size ?? 12

  let rows = [...MOCK_DOCUMENTS]

  if (query.keyword) {
    const k = query.keyword.toLowerCase()
    rows = rows.filter((d) => d.title.toLowerCase().includes(k))
  }
  if (query.status) rows = rows.filter((d) => d.status === query.status)
  if (query.type) rows = rows.filter((d) => d.type === query.type)
  // 概念筛选只在真实后端生效；mock 里没有概念标签，保持原列表
  if (query.concept) rows = rows.filter((d) => d.id % 5 === 0)
  if (query.courseId) {
    // mock 里没有真实的课程归属，这里按 id 取模模拟，保证筛选后确实会变
    rows = rows.filter((d) => d.id % 6 === query.courseId! % 6 || d.id === query.courseId)
    if (!rows.length) rows = MOCK_DOCUMENTS.filter((d) => d.id <= 3)
  }

  const sort = query.sort ?? 'updated'
  if (sort === 'name') rows.sort((a, b) => a.title.localeCompare(b.title, 'zh'))
  if (sort === 'size') rows.sort((a, b) => (b.sizeBytes ?? 0) - (a.sizeBytes ?? 0))
  // updated 保持数据原顺序（mock 里已按时间倒序排好）

  const start = (page - 1) * size
  return { records: rows.slice(start, start + size), total: rows.length, page, size }
}

export const documentApi = {
  /** 文档列表（分页 + 筛选） */
  list(query: DocQuery = {}): Promise<PageResult<DocumentItem>> {
    const page = query.page ?? 1
    const size = query.size ?? 12
    return pick({
      mock: () => filterMock(query),
      empty: () => ({ records: [], total: 0, page, size }),
      api: () => http.get<PageResult<DocumentItem>>('/api/documents', query as Record<string, unknown>),
    })
  },

  /** 最近打开，用于工作台侧栏 */
  recent(limit = 6): Promise<DocumentItem[]> {
    return pick({
      mock: () => MOCK_DOCUMENTS.slice(0, limit),
      empty: () => [],
      api: () => http.get<DocumentItem[]>('/api/documents/recent', { limit }),
      delay: 160,
    })
  },

  /** 收藏。重复收藏是幂等的，后端不会报错 */
  favorite(id: number): Promise<void> {
    return pick({
      mock: () => {
        if (!mockFavorites.includes(id)) mockFavorites.unshift(id)
      },
      empty: () => undefined,
      api: () => http.post<void>(`/api/documents/${id}/favorite`),
      delay: 80,
    })
  },

  /** 取消收藏。本来没收藏也当成成功 */
  unfavorite(id: number): Promise<void> {
    return pick({
      mock: () => {
        const at = mockFavorites.indexOf(id)
        if (at >= 0) mockFavorites.splice(at, 1)
      },
      empty: () => undefined,
      api: () => http.del<void>(`/api/documents/${id}/favorite`),
      delay: 80,
    })
  },

  /** 收藏列表，按收藏时间倒序 */
  favorites(): Promise<DocumentItem[]> {
    return pick<DocumentItem[]>({
      mock: () =>
        mockFavorites
          .map((id) => MOCK_DOCUMENTS.find((d) => d.id === id))
          .filter((d): d is DocumentItem => !!d),
      empty: () => [],
      api: () => http.get<DocumentItem[]>('/api/documents/favorites'),
      delay: 160,
    })
  },

  /** 课程列表 */
  courses(): Promise<Course[]> {
    return pick({
      mock: () => MOCK_COURSES,
      empty: () => [],
      api: () => http.get<Course[]>('/api/courses'),
      delay: 160,
    })
  },

  /**
   * 原始文件字节流。
   *
   * <p>阅读器做保真渲染用：PDF 交给 pdf.js、DOCX 交给 docx-preview，
   * 都是拿原始文件自己画，不再经过后端的文本切块。
   */
  async rawBlob(id: number): Promise<Blob> {
    if (DATA_SOURCE !== 'api') {
      throw new Error('当前数据源没有原始文件')
    }
    return http.get<Blob>(`/api/documents/${id}/raw`, undefined, { responseType: 'blob' })
  },

  /** 单个文档详情 */
  get(id: number): Promise<DocumentItem> {
    return pick({
      mock: () => {
        const found = MOCK_DOCUMENTS.find((d) => d.id === id)
        if (!found) throw new Error('文档不存在')
        return found
      },
      empty: () => {
        throw new Error('文档不存在')
      },
      api: () => http.get<DocumentItem>(`/api/documents/${id}`),
    })
  },

  /** 新建空文档 */
  createBlank(title?: string): Promise<CreateDocumentResult> {
    return pick({
      mock: () => ({ documentId: Date.now() }),
      empty: () => {
        throw new Error('后端尚未就绪，无法新建文档')
      },
      api: () => http.post<CreateDocumentResult>('/api/documents', { title }),
      delay: 400,
    })
  },

  /**
   * 上传文件。返回的文档状态是 PARSING，解析在后台异步进行，
   * 调用方用 {@link documentApi.get} 轮询直到 READY / FAILED。
   */
  upload(file: File, options: UploadOptions = {}): Promise<DocumentItem> {
    return pick<DocumentItem>({
      mock: async () => {
        for (let p = 0; p <= 100; p += 20) {
          await new Promise((r) => setTimeout(r, 90))
          options.onProgress?.(p)
        }
        return {
          id: Date.now(),
          title: file.name,
          type: 'MARKDOWN' as const,
          status: 'READY' as const,
          chunkCount: 3,
          updatedAt: new Date().toISOString(),
        }
      },
      empty: () => {
        options.onProgress?.(0)
        throw new Error('后端尚未就绪，无法上传')
      },
      api: async () => {
        const form = new FormData()
        form.append('file', file)
        if (options.transcript) form.append('transcript', options.transcript)
        if (options.courseId != null) form.append('courseId', String(options.courseId))
        return http.post<DocumentItem>('/api/documents/upload', form, {
          headers: { 'Content-Type': 'multipart/form-data' },
          onUploadProgress: (e) => {
            if (e.total) options.onProgress?.(Math.round((e.loaded / e.total) * 100))
          },
        })
      },
      delay: 0,
    })
  },

  /** 文档正文内容，供阅读器渲染 */
  content(id: number): Promise<DocumentContent> {
    return pick<DocumentContent>({
      mock: () => {
        const found = MOCK_CONTENTS[id]
        if (!found) throw new Error('这份文档还没有可展示的内容')
        return found
      },
      empty: () => {
        throw new Error('后端尚未就绪，暂无文档内容')
      },
      api: () => http.get<DocumentContent>(`/api/documents/${id}/content`),
      delay: 200,
    })
  },

  /** 重新解析失败的文档 */
  retry(id: number): Promise<void> {
    return pick({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法重试')
      },
      api: () => http.post<void>(`/api/documents/${id}/parse`),
      delay: 500,
    })
  },

  /** 删除文档 */
  remove(id: number): Promise<void> {
    return pick({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法删除')
      },
      api: () => http.del<void>(`/api/documents/${id}`),
      delay: 300,
    })
  },
}