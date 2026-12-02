import { http } from '../client'
import { pick } from '../config'
import { MOCK_OVERVIEW } from '../mock/data'
import type { OverviewStats, StatsRange } from '@/types/models'

const EMPTY_OVERVIEW: OverviewStats = {
  newDocsThisWeek: 0,
  totalChats: 0,
  independentRate: 0,
}

export const statsApi = {
  /** 工作台/统计页的概览数字。range 对应时间范围下拉框 */
  overview(range: StatsRange = '30d'): Promise<OverviewStats> {
    return pick({
      mock: () => MOCK_OVERVIEW,
      empty: () => EMPTY_OVERVIEW,
      api: () => http.get<OverviewStats>('/api/stats/overview', { range }),
      delay: 180,
    })
  },
}
