import { http } from '../client'
import { DATA_SOURCE, mockDelay } from '../config'
import { MOCK_TASKS } from '../mock/data'
import type { TaskItem } from '@/types/models'

export const taskApi = {
  async running(): Promise<TaskItem[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(140)
      return MOCK_TASKS
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<TaskItem[]>('/api/tasks/running')
  },
}
