import { http } from '../client'
import { DATA_SOURCE, mockDelay } from '../config'
import { MOCK_OVERVIEW } from '../mock/data'
import type { OverviewStats } from '@/types/models'

const EMPTY_OVERVIEW: OverviewStats = {
  newDocsThisWeek: 0,
  totalChats: 0,
  independentRate: 0,
}

export const statsApi = {
  async overview(): Promise<OverviewStats> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(180)
      return MOCK_OVERVIEW
    }
    if (DATA_SOURCE === 'empty') return EMPTY_OVERVIEW
    return http.get<OverviewStats>('/api/stats/overview')
  },
}
