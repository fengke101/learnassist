import { http } from '../client'
import { pick } from '../config'
import { MOCK_COURSES } from '../mock/data'
import type { Course, CourseDetail } from '@/types/models'

/** 导入课程时提交的信息（name 必填，description 预留） */
export interface ImportCoursePayload {
  name: string
  description?: string
}

const emptyDetail = (id: number, name: string): CourseDetail => ({
  id,
  name,
  docCount: 0,
  conversationCount: 0,
  itemCount: 0,
  questionReadyCount: 0,
  dueCount: 0,
  masteryAvg: 0,
  documents: [],
  conversations: [],
  reviewItems: [],
  candidates: { documents: [], conversations: [] },
})

/**
 * 课程 = 资料组 + 对话组 + 题库。
 * 资料、对话、复习项通过这里归入/移出课程；复习页按课程筛选、课程页按资料生成复习题。
 */
export const courseApi = {
  /** 课程列表（含 资料/对话/题库/待复习/掌握度 统计） */
  list(): Promise<Course[]> {
    return pick<Course[]>({
      mock: () => MOCK_COURSES,
      empty: () => [],
      api: () => http.get<Course[]>('/api/courses'),
      delay: 160,
    })
  },

  /** 课程详情：资料组 / 对话组 / 题库 / 可添加的候选 */
  detail(id: number): Promise<CourseDetail> {
    return pick<CourseDetail>({
      mock: () => emptyDetail(id, '模拟课程'),
      empty: () => {
        throw new Error('后端尚未就绪，无法读取课程详情')
      },
      api: () => http.get<CourseDetail>(`/api/courses/${id}`),
      delay: 200,
    })
  },

  /** 新建课程 */
  create(name: string): Promise<CourseDetail> {
    return pick<CourseDetail>({
      mock: () => emptyDetail(Date.now(), name),
      empty: () => {
        throw new Error('后端尚未就绪，无法创建课程')
      },
      api: () => http.post<CourseDetail>('/api/courses', { name }),
      delay: 260,
    })
  },

  /** 导入一门课程（顶栏「导入课程」用；当前等价于新建） */
  importCourse(payload: ImportCoursePayload): Promise<Course> {
    return pick<Course>({
      mock: () => ({ id: Date.now(), name: payload.name, docCount: 0 }),
      empty: () => {
        throw new Error('后端尚未就绪，无法导入课程')
      },
      api: () => http.post<Course>('/api/courses/import', payload),
      delay: 400,
    })
  },

  /** 改课程名称/颜色 */
  update(id: number, payload: { name?: string; color?: string }): Promise<CourseDetail> {
    return pick<CourseDetail>({
      mock: () => emptyDetail(id, payload.name || '模拟课程'),
      empty: () => {
        throw new Error('后端尚未就绪，无法修改课程')
      },
      api: () => http.put<CourseDetail>(`/api/courses/${id}`, payload),
      delay: 220,
    })
  },

  /** 删除课程（资料/对话/题库转为未归课程，不删原始数据） */
  remove(id: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法删除课程')
      },
      api: () => http.del<void>(`/api/courses/${id}`),
      delay: 220,
    })
  },

  /** 把文档加入课程资料组 */
  attachDocument(courseId: number, documentId: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪')
      },
      api: () => http.post<void>(`/api/courses/${courseId}/documents`, { documentId }),
      delay: 200,
    })
  },

  /** 把文档移出课程资料组 */
  detachDocument(courseId: number, documentId: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪')
      },
      api: () => http.del<void>(`/api/courses/${courseId}/documents/${documentId}`),
      delay: 200,
    })
  },

  /** 把对话加入课程对话组 */
  attachConversation(courseId: number, conversationId: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪')
      },
      api: () => http.post<void>(`/api/courses/${courseId}/conversations`, { conversationId }),
      delay: 200,
    })
  },

  /** 把对话移出课程对话组 */
  detachConversation(courseId: number, conversationId: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪')
      },
      api: () => http.del<void>(`/api/courses/${courseId}/conversations/${conversationId}`),
      delay: 200,
    })
  },
}
