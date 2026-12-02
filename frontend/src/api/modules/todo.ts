import { http } from '../client'
import { pick } from '../config'
import { MOCK_TODOS } from '../mock/data'
import type { TodoItem } from '@/types/models'

export const todoApi = {
  /** 今日待办 */
  list(): Promise<TodoItem[]> {
    return pick({
      mock: () => MOCK_TODOS,
      empty: () => [],
      api: () => http.get<TodoItem[]>('/api/todos'),
      delay: 160,
    })
  },

  /** 勾选 / 取消勾选 */
  toggle(id: number, done: boolean): Promise<void> {
    return pick({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法更新待办')
      },
      api: () => http.put<void>(`/api/todos/${id}`, { done }),
      delay: 260,
    })
  },

  /** 新建待办 */
  create(title: string): Promise<TodoItem> {
    return pick<TodoItem>({
      mock: () => ({ id: Date.now(), title, done: false }),
      empty: () => {
        throw new Error('后端尚未就绪，无法新建待办')
      },
      api: () => http.post<TodoItem>('/api/todos', { title }),
      delay: 300,
    })
  },
}
