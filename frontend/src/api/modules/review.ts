import { http } from '../client'
import { DATA_SOURCE, mockDelay } from '../config'
import { MOCK_REVIEWS } from '../mock/data'
import type { ReviewItem } from '@/types/models'

export const reviewApi = {
  async queue(): Promise<ReviewItem[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(180)
      return MOCK_REVIEWS
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<ReviewItem[]>('/api/review/queue')
  },
}
