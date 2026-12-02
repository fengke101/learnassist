import { http } from '../client'
import { pick } from '../config'
import { MOCK_REVIEWS } from '../mock/data'
import type { ReviewItem, ReviewSortKey } from '@/types/models'

function sortMock(rows: ReviewItem[], sort: ReviewSortKey): ReviewItem[] {
  const copy = [...rows]
  if (sort === 'mastery') copy.sort((a, b) => (a.mastery ?? 0) - (b.mastery ?? 0))
  if (sort === 'interval') copy.sort((a, b) => a.reviewCount - b.reviewCount)
  if (sort === 'subject') copy.sort((a, b) => a.subject.localeCompare(b.subject, 'zh'))
  return copy
}

export const reviewApi = {
  /** 待复习队列。sort 决定排序方式，与列表上的下拉框对应 */
  queue(sort: ReviewSortKey = 'mastery'): Promise<ReviewItem[]> {
    return pick({
      mock: () => sortMock(MOCK_REVIEWS, sort),
      empty: () => [],
      api: () => http.get<ReviewItem[]>('/api/review/queue', { sort }),
      delay: 180,
    })
  },

  /** 开始复习某个知识点，返回将要展示的题面 id */
  start(itemId: number): Promise<{ sessionId: number; itemId: number }> {
    return pick({
      mock: () => ({ sessionId: Date.now(), itemId }),
      empty: () => {
        throw new Error('后端尚未就绪，无法开始复习')
      },
      api: () => http.post<{ sessionId: number; itemId: number }>(`/api/review/${itemId}/start`),
      delay: 400,
    })
  },
}
