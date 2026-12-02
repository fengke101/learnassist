import { http } from '../client'
import { USE_MOCK, mockDelay } from '../config'
import { MOCK_OVERVIEW } from '../mock/data'
import type { OverviewStats } from '@/types/models'

export const statsApi = {
  /** 工作台顶部三个数字 */
  async overview(): Promise<OverviewStats> {
    if (USE_MOCK) {
      await mockDelay(180)
      return MOCK_OVERVIEW
    }
    return http.get<OverviewStats>('/api/stats/overview')
  },
}
