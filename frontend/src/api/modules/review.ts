import { http } from '../client'
import { USE_MOCK, mockDelay } from '../config'
import { MOCK_REVIEWS } from '../mock/data'
import type { ReviewItem } from '@/types/models'

export const reviewApi = {
  /** 待复习队列 */
  async queue(): Promise<ReviewItem[]> {
    if (USE_MOCK) {
      await mockDelay(180)
      return MOCK_REVIEWS
    }
    return http.get<ReviewItem[]>('/api/review/queue')
  },
}
