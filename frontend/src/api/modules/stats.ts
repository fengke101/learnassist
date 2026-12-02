import { http } from '../client'
import { pick } from '../config'
import { MOCK_MASTERY, MOCK_OVERVIEW, makeCost, makeTrend } from '../mock/stats'
import type { OverviewStats, StatsDetail, StatsRange } from '@/types/models'

const EMPTY_OVERVIEW: OverviewStats = {
  newDocsThisWeek: 0,
  totalChats: 0,
  independentRate: 0,
}

function daysOf(range: StatsRange): number {
  if (range === '7d') return 7
  if (range === 'all') return 90
  return 30
}

export const statsApi = {
  /** 工作台/统计页的概览数字 */
  overview(range: StatsRange = '30d'): Promise<OverviewStats> {
    return pick({
      mock: () => MOCK_OVERVIEW,
      empty: () => EMPTY_OVERVIEW,
      api: () => http.get<OverviewStats>('/api/stats/overview', { range }),
      delay: 180,
    })
  },

  /** 统计页完整数据：趋势、掌握度、消耗 */
  detail(range: StatsRange = '30d'): Promise<StatsDetail> {
    return pick<StatsDetail>({
      mock: () => {
        const days = daysOf(range)
        const trend = makeTrend(days)
        const cost = makeCost(days)
        return {
          range,
          overview: MOCK_OVERVIEW,
          trend,
          mastery: MOCK_MASTERY,
          cost,
          totalCost: Number(cost.reduce((n, c) => n + c.cost, 0).toFixed(2)),
          totalTokens: cost.reduce((n, c) => n + c.tokens, 0),
        }
      },
      empty: () => ({
        range,
        overview: EMPTY_OVERVIEW,
        trend: [],
        mastery: [],
        cost: [],
        totalCost: 0,
        totalTokens: 0,
      }),
      api: () => http.get<StatsDetail>('/api/stats/detail', { range }),
      delay: 220,
    })
  },
}
