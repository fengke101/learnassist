import { getApiBase } from '../base'
import { http } from '../client'
import { DATA_SOURCE, pick } from '../config'
import { MOCK_MASTERY, MOCK_OVERVIEW, makeCost, makeTrend } from '../mock/stats'
import type { OverviewStats, StatsDetail, StatsRange, StudyDuration } from '@/types/models'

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

export interface UnderstandingPoint {
  date: string
  /** 当天给了多少次帮助 */
  total: number
  /** 用户反馈「这次想通了」的次数 */
  helpful: number
  /** 后续复习真的独立做对的次数 */
  resolved: number
  /** resolved / total */
  resolvedRate: number
  helpfulRate: number
  l1: number
  l2: number
  l3: number
}

export interface UnderstandingData {
  range: StatsRange
  points: UnderstandingPoint[]
  total: number
  helpful: number
  resolved: number
  resolvedRate: number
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

  /** 学习时长统计 */
  duration(range: StatsRange = '30d'): Promise<StudyDuration> {
    return pick<StudyDuration>({
      mock: () => ({
        totalMinutes: 1860,
        averageMinutesPerDay: 62,
        byDay: ['一', '二', '三', '四', '五', '六', '日'].map((d, i) => ({
          day: d,
          minutes: 40 + ((i * 17) % 50),
        })),
      }),
      empty: () => ({ totalMinutes: 0, averageMinutesPerDay: 0, byDay: [] }),
      api: () => http.get<StudyDuration>('/api/stats/duration', { range }),
      delay: 200,
    })
  },

  /**
   * 导出 CSV。
   *
   * <p>不能用 <a download> 直接链过去——下载请求带不上 la-token 请求头，
   * 后端会当未登录。这里用 fetch 拿 blob 再触发下载。
   */
  async exportCsv(range: StatsRange = '30d'): Promise<void> {
    if (DATA_SOURCE !== 'api') {
      throw new Error('后端尚未就绪，无法导出')
    }
    const token = localStorage.getItem('la-token') ?? ''
    const resp = await fetch(`${getApiBase()}/api/stats/export?range=${range}`, {
      headers: token ? { 'la-token': token } : {},
    })
    if (!resp.ok) {
      throw new Error(`导出失败：HTTP ${resp.status}`)
    }
    const blob = await resp.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `learnassist-stats-${range}.csv`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
  },

  /** 理解度曲线：帮了之后真的学会了吗 */
  understanding(range: StatsRange = '30d'): Promise<UnderstandingData> {
    return pick<UnderstandingData>({
      mock: () => ({
        range,
        points: [],
        total: 0,
        helpful: 0,
        resolved: 0,
        resolvedRate: 0,
      }),
      empty: () => ({
        range,
        points: [],
        total: 0,
        helpful: 0,
        resolved: 0,
        resolvedRate: 0,
      }),
      api: () => http.get<UnderstandingData>('/api/stats/understanding', { range }),
      delay: 200,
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