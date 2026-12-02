import { ElMessage } from 'element-plus'

/**
 * 全局轻提示。集中一处，便于以后换成自研 toast。
 */
export const toast = {
  success(msg: string) {
    ElMessage.success(msg)
  },
  error(msg: string) {
    ElMessage.error(msg)
  },
  info(msg: string) {
    ElMessage.info(msg)
  },
}

/** 把任意异常转成可展示文案 */
export function errorText(e: unknown): string {
  if (e instanceof Error) return e.message
  return String(e)
}
