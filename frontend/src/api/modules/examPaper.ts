import { http } from '../client'
import { DATA_SOURCE, pick } from '../config'
import type { ExamPaperDetail, ExamPaperSummary, QuestionType } from '@/types/models'

export interface GeneratePaperPayload {
  courseId: number
  title?: string
  /** 各题型数量：SINGLE 单选 / MULTI 多选 / JUDGE 判断 / FILL 填空 / SHORT 简答 */
  counts: Partial<Record<QuestionType, number>>
  /** 参考试卷文本（可选；AI 参考其题型风格、难度与表述，题量以 counts 为准） */
  referenceText?: string
  /** 参考试卷名称（可选，仅用于展示与来源标注） */
  referenceTitle?: string
}

export interface ParsedReference {
  filename: string
  title: string
  text: string
  charCount: number
}

/** 出卷：按课程资料生成试卷（可选参考试卷），查看/下载/删除 */
export const examPaperApi = {
  list(): Promise<ExamPaperSummary[]> {
    return pick<ExamPaperSummary[]>({
      mock: () => [],
      empty: () => [],
      api: () => http.get<ExamPaperSummary[]>('/api/exam-papers'),
      delay: 160,
    })
  },

  detail(id: number): Promise<ExamPaperDetail> {
    return pick<ExamPaperDetail>({
      mock: () => {
        throw new Error('演示模式不支持查看试卷')
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法查看试卷')
      },
      api: () => http.get<ExamPaperDetail>(`/api/exam-papers/${id}`),
      delay: 200,
    })
  },

  /** 生成试卷（按题型分节多次调用模型，可能耗时十几秒；超时放宽） */
  generate(payload: GeneratePaperPayload): Promise<ExamPaperDetail> {
    return pick<ExamPaperDetail>({
      mock: () => {
        throw new Error('演示模式不支持出卷')
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法出卷')
      },
      api: () => http.post<ExamPaperDetail>('/api/exam-papers/generate', payload, { timeout: 180_000 }),
      delay: 800,
    })
  },

  remove(id: number): Promise<void> {
    return pick<void>({
      mock: () => undefined,
      empty: () => {
        throw new Error('后端尚未就绪，无法删除试卷')
      },
      api: () => http.del<void>(`/api/exam-papers/${id}`),
      delay: 220,
    })
  },

  /** 上传参考试卷文件（pdf / docx / doc / pptx / txt / md），解析成纯文本供生成参考 */
  async parseReference(file: File): Promise<ParsedReference> {
    if (DATA_SOURCE !== 'api') {
      throw new Error('后端尚未就绪，无法解析参考试卷')
    }
    const form = new FormData()
    form.append('file', file)
    return http.post<ParsedReference>('/api/exam-papers/reference/parse', form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 120_000,
    })
  },

  /** 下载试卷或答案解析（Markdown；part=paper 试卷 / answer 参考答案） */
  async download(id: number, part: 'paper' | 'answer', filename: string): Promise<void> {
    if (DATA_SOURCE !== 'api') {
      throw new Error('后端尚未就绪，无法下载试卷')
    }
    const blob = await http.get<Blob>(`/api/exam-papers/${id}/download`, { part }, { responseType: 'blob' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = filename
    document.body.appendChild(a)
    a.click()
    a.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  },
}
