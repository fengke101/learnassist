/**
 * 是否使用本地 mock 数据。后端接口就绪后，把 .env 里 VITE_USE_MOCK 设为 false，
 * 各 api 模块会自动改走真实请求，组件无需改动。
 */
export const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

/** 模拟网络延迟，让 loading 态在开发时可见 */
export const mockDelay = (ms = 240) => new Promise<void>((resolve) => setTimeout(resolve, ms))
