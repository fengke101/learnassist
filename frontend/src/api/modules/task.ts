import { http } from '../client'
import { pick } from '../config'
import { MOCK_TASKS } from '../mock/data'
import type { TaskItem } from '@/types/models'

export const taskApi = {
  /** 正在执行的任务 */
  running(): Promise<TaskItem[]> {
    return pick({
      mock: () => MOCK_TASKS,
      empty: () => [],
      api: () => http.get<TaskItem[]>('/api/tasks/running'),
      delay: 140,
    })
  },

  /** 全部任务（底部任务抽屉展开时用） */
  list(): Promise<TaskItem[]> {
    return pick({
      mock: () => MOCK_TASKS,
      empty: () => [],
      api: () => http.get<TaskItem[]>('/api/tasks'),
      delay: 160,
    })
  },

  /** 取消任务 */
  cancel(id: number): Promise<void> {
    return pick({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法取消任务')
      },
      api: () => http.post<void>(`/api/tasks/${id}/cancel`),
      delay: 260,
    })
  },
}
