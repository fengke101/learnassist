import { http } from '../client'
import { USE_MOCK, mockDelay } from '../config'
import { MOCK_TASKS } from '../mock/data'
import type { TaskItem } from '@/types/models'

export const taskApi = {
  /** 正在后台执行的任务（解析、向量化等） */
  async running(): Promise<TaskItem[]> {
    if (USE_MOCK) {
      await mockDelay(140)
      return MOCK_TASKS
    }
    return http.get<TaskItem[]>('/api/tasks/running')
  },
}
