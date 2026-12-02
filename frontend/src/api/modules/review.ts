import { http } from '../client'
import { pick } from '../config'
import { MOCK_ANSWERS, MOCK_EXPLANATIONS, MOCK_QUESTIONS } from '../mock/questions'
import { MOCK_REVIEWS } from '../mock/data'
import type { AnswerResult, ReviewItem, ReviewQuestion, ReviewSortKey } from '@/types/models'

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

  /** 取某个知识点的题目 */
  question(itemId: number): Promise<ReviewQuestion> {
    return pick<ReviewQuestion>({
      mock: () => {
        const found = MOCK_QUESTIONS[itemId]
        if (!found) throw new Error('这个知识点还没有题目')
        return found
      },
      empty: () => {
        throw new Error('后端尚未就绪，暂无题目')
      },
      api: () => http.get<ReviewQuestion>(`/api/review/items/${itemId}/question`),
      delay: 260,
    })
  },

  /** 提交答案，后端判定并返回解析 */
  answer(itemId: number, chosenKey: string): Promise<AnswerResult> {
    return pick<AnswerResult>({
      mock: () => {
        const q = MOCK_QUESTIONS[itemId]
        if (!q) throw new Error('题目不存在')
        const correctKey = MOCK_ANSWERS[itemId] ?? 'A'
        return {
          correct: chosenKey === correctKey,
          correctKey,
          explanation: MOCK_EXPLANATIONS[itemId] ?? '本题暂无解析。',
          helpLevel: 'L2',
        }
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法判题')
      },
      api: () =>
        http.post<AnswerResult>(`/api/review/items/${itemId}/answer`, { chosenKey }),
      delay: 320,
    })
  },

  /** 开始一轮复习，返回本次要做的题目顺序 */
  start(itemIds?: number[]): Promise<{ sessionId: number; itemIds: number[] }> {
    return pick({
      mock: () => ({
        sessionId: Date.now(),
        itemIds: itemIds ?? MOCK_REVIEWS.map((r) => r.id),
      }),
      empty: () => {
        throw new Error('后端尚未就绪，无法开始复习')
      },
      api: () => http.post<{ sessionId: number; itemIds: number[] }>('/api/review/start', { itemIds }),
      delay: 300,
    })
  },
}
