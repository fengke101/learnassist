/**
 * 数据源模式：
 *   mock  —— 使用 api/mock/data.ts 里的假数据，用于看页面有内容时的样子
 *   empty —— 返回空集合，用于看页面骨架与空态（当前默认）
 *   api   —— 走真实后端接口
 *
 * 在 .env 里改 VITE_DATA_SOURCE 即可切换，组件无需改动。
 */
export type DataSource = 'mock' | 'empty' | 'api'

export const DATA_SOURCE: DataSource =
  (import.meta.env.VITE_DATA_SOURCE as DataSource | undefined) ?? 'empty'

/** 模拟网络延迟，让 loading 态在开发时可见 */
export const mockDelay = (ms = 240) => new Promise<void>((resolve) => setTimeout(resolve, ms))
