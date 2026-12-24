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

export interface GenerateReviewResult {
  courseId: number
  courseName: string
  generated: number
  failed: number
  /** 本次实际轮流出题的题型列表 */
  types?: string[]
  /** 本次出题覆盖的资料份数（多资料课程按资料公平轮流） */
  sourceDocCount?: number
  itemIds: number[]
}

export const reviewApi = {
  /**
   * 待复习队列（带课程/资料来源）。sort 决定排序方式；
   * courseId 可选：不传 = 全部，0 = 未归课程，>0 = 指定课程。
   */
  queue(sort: ReviewSortKey = 'mastery', courseId?: number | null): Promise<ReviewItem[]> {
    return pick({
      mock: () => sortMock(MOCK_REVIEWS, sort),
      empty: () => [],
      api: () =>
        http.get<ReviewItem[]>('/api/review/queue', courseId != null ? { sort, courseId } : { sort }),
      delay: 180,
    })
  },

  /** 取某个知识点的题目（后端优先模型按资料生成的题；旧固定题会现场重新生成） */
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

  /** 换一题：按关联资料重新生成一道单选题 */
  regenerateQuestion(itemId: number): Promise<ReviewQuestion> {
    return pick<ReviewQuestion>({
      mock: () => {
        const found = MOCK_QUESTIONS[itemId]
        if (!found) throw new Error('这个知识点还没有题目')
        return { ...found, id: found.id + 1000, stem: found.stem + '（换一题）' }
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法换题')
      },
      api: () =>
        http.post<ReviewQuestion>(`/api/review/items/${itemId}/question/regenerate`, undefined, {
          timeout: 60_000,
        }),
      delay: 400,
    })
  },

  /**
   * 提交答案，后端判定并返回解析；questionId 指定按展示的那道题判分。
   * 选择题/判断题/多选题传 chosenKey（多选为升序字母串，如 ABD）；填空题传 answerText。
   */
  answer(
    itemId: number,
    chosenKey: string | null,
    answerText?: string | null,
    questionId?: number | null,
  ): Promise<AnswerResult> {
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
        http.post<AnswerResult>(`/api/review/items/${itemId}/answer`, {
          chosenKey: chosenKey ?? null,
          answerText: answerText ?? null,
          questionId: questionId ?? null,
        }),
      delay: 320,
    })
  },

  /**
   * 按课程资料 AI 生成复习题（写入课程题库）。
   * types 为空时后端默认四种客观题混合（单选/多选/判断/填空）；可指定其中若干种。
   */
  generate(courseId: number, count = 3, types?: string[]): Promise<GenerateReviewResult> {
    return pick<GenerateReviewResult>({
      mock: () => ({
        courseId,
        courseName: '模拟课程',
        generated: count,
        failed: 0,
        itemIds: [],
      }),
      empty: () => {
        throw new Error('后端尚未就绪，无法生成复习题')
      },
      api: () =>
        http.post<GenerateReviewResult>(
          '/api/review/generate',
          types && types.length ? { courseId, count, types } : { courseId, count },
          { timeout: 120_000 },
        ),
      delay: 800,
    })
  },

  /** 移除一个复习项及其题目（课程题库管理/清理用） */
  removeItem(itemId: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法移除复习项')
      },
      api: () => http.del<void>(`/api/review/items/${itemId}`),
      delay: 220,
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
