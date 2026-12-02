/** 统计页的假数据。用确定性算法生成，刷新不会跳变 */
import type { CostPoint, MasteryItem, StatPoint } from '@/types/models'

export const MOCK_OVERVIEW = {
  newDocsThisWeek: 12,
  totalChats: 248,
  independentRate: 68,
  newDocsTrend: '↑3',
  chatsTrend: '↑12%',
  rateTrend: '↑8%',
}

/** 生成趋势：独立完成率缓慢上升，求助次数缓慢下降 */
export function makeTrend(days: number): StatPoint[] {
  const out: StatPoint[] = []
  const today = new Date()
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date(today.getTime() - i * 86400_000)
    const t = (days - i) / days
    out.push({
      date: `${d.getMonth() + 1}/${d.getDate()}`,
      independentRate: Math.round(52 + 16 * t + Math.sin(i / 2.6) * 3.5),
      helpCount: Math.max(2, Math.round(14 - 6 * t + Math.sin(i / 1.9) * 2.4)),
    })
  }
  return out
}

const WEEK_LABEL = ['日', '一', '二', '三', '四', '五', '六']

/** 生成最近 N 天的消耗，只取最后 7 天用于柱状图 */
export function makeCost(days: number): CostPoint[] {
  const out: CostPoint[] = []
  const today = new Date()
  for (let i = 6; i >= 0; i--) {
    const d = new Date(today.getTime() - i * 86400_000)
    const seed = (days + i) % 5
    const cost = Number((0.02 + seed * 0.012 + (i % 3) * 0.008).toFixed(3))
    out.push({
      day: WEEK_LABEL[d.getDay()]!,
      cost,
      tokens: Math.round(cost * 32000),
    })
  }
  return out
}

export const MOCK_MASTERY: MasteryItem[] = [
  { name: '级数收敛判别', subject: '高数', mastery: 38 },
  { name: '大数定律', subject: '概率', mastery: 45 },
  { name: '特征值计算', subject: '线代', mastery: 61 },
  { name: '红黑树性质', subject: '数构', mastery: 74 },
  { name: 'TCP 三次握手', subject: '计网', mastery: 88 },
  { name: '进程状态转换', subject: '操统', mastery: 92 },
]
