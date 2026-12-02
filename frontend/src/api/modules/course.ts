import { http } from '../client'
import { pick } from '../config'
import type { Course, CreateDocumentResult } from '@/types/models'

/** 导入课程时提交的信息，字段待后端确认 */
export interface ImportCoursePayload {
  name: string
  description?: string
}

export const courseApi = {
  /** 导入一门课程（会创建课程目录并挂载已有文档） */
  importCourse(payload: ImportCoursePayload): Promise<Course> {
    return pick({
      mock: () => ({ id: Date.now(), name: payload.name, docCount: 0 }),
      empty: () => {
        throw new Error('后端尚未就绪，无法导入课程')
      },
      api: () => http.post<Course>('/api/courses/import', payload),
      delay: 600,
    })
  },

  /** 把文档归入课程 */
  attachDocument(courseId: number, documentId: number): Promise<CreateDocumentResult> {
    return pick({
      mock: () => ({ documentId }),
      empty: () => {
        throw new Error('后端尚未就绪')
      },
      api: () => http.post<CreateDocumentResult>(`/api/courses/${courseId}/documents`, { documentId }),
      delay: 300,
    })
  },
}
