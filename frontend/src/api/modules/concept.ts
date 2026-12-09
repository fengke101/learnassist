import { http } from '../client'
import { pick } from '../config'

export interface ConceptStat {
  concept: string
  /** 出现在几份资料里 */
  docCount: number
}

export interface ConceptDoc {
  docId: number
  docTitle: string
  firstPage: number | null
}

export const conceptApi = {
  /** 概念脉络：术语 → 出现几份资料 */
  list(limit = 40): Promise<ConceptStat[]> {
    return pick({
      mock: () => [],
      empty: () => [],
      api: () => http.get<ConceptStat[]>('/api/concepts', { limit }),
      delay: 160,
    })
  },

  /** 某概念出现在哪些文档 */
  documents(concept: string): Promise<ConceptDoc[]> {
    return pick({
      mock: () => [],
      empty: () => [],
      api: () => http.get<ConceptDoc[]>(`/api/concepts/${encodeURIComponent(concept)}/documents`),
      delay: 140,
    })
  },
}
