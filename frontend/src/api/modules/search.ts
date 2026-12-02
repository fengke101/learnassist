import { http } from '../client'
import { pick } from '../config'
import { MOCK_CONVERSATIONS, MOCK_DOCUMENTS } from '../mock/data'
import type { SearchResultItem } from '@/types/models'

export const searchApi = {
  /** 全局搜索：文档、会话、知识点 */
  query(keyword: string): Promise<SearchResultItem[]> {
    const k = keyword.trim().toLowerCase()
    return pick({
      mock: () => {
        if (!k) return []
        const docs: SearchResultItem[] = MOCK_DOCUMENTS.filter((d) =>
          d.title.toLowerCase().includes(k),
        ).map((d) => ({ type: 'DOCUMENT', id: d.id, title: d.title, snippet: `${d.pageCount ?? 0} 页` }))
        const convs: SearchResultItem[] = MOCK_CONVERSATIONS.filter((c) =>
          c.title.toLowerCase().includes(k),
        ).map((c) => ({ type: 'CONVERSATION', id: c.id, title: c.title, snippet: c.updatedAt }))
        return [...docs, ...convs]
      },
      empty: () => [],
      api: () => http.get<SearchResultItem[]>('/api/search', { keyword }),
      delay: 220,
    })
  },
}
