/**
 * 数据源模式：
 *   mock  —— 使用 api/mock/data.ts 里的假数据
 *   empty —— 返回空集合（默认，用于看页面骨架）
 *   api   —— 走真实后端接口
 *
 * 在 .env 里改 VITE_DATA_SOURCE 即可切换，组件无需改动。
 */
export type DataSource = 'mock' | 'empty' | 'api'

export const DATA_SOURCE: DataSource =
  (import.meta.env.VITE_DATA_SOURCE as DataSource | undefined) ?? 'empty'

/** 模拟网络延迟，让 loading 态在开发时可见 */
export const mockDelay = (ms = 240) => new Promise<void>((resolve) => setTimeout(resolve, ms))

interface SourceOptions<T> {
  /** mock 模式下的返回值（可以是同步） */
  mock: () => T | Promise<T>
  /** empty 模式下的返回值 */
  empty: () => T | Promise<T>
  /** api 模式下的真实请求 */
  api: () => Promise<T>
  /** mock 模式的延迟毫秒数 */
  delay?: number
}

/**
 * 按当前数据源选择实现。每个 api 方法只需要声明三种返回值，
 * 不用重复写 if / else 与延迟逻辑。
 */
export async function pick<T>(opts: SourceOptions<T>): Promise<T> {
  if (DATA_SOURCE === 'mock') {
    await mockDelay(opts.delay ?? 240)
    return opts.mock()
  }
  if (DATA_SOURCE === 'empty') {
    return opts.empty()
  }
  return opts.api()
}
