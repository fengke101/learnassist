import { http } from '../client'
import { pick } from '../config'
import type { FeedbackPayload, FeedbackResult } from '@/types/models'

export const feedbackApi = {
  /** 提交问题反馈或建议 */
  submit(payload: FeedbackPayload): Promise<FeedbackResult> {
    return pick<FeedbackResult>({
      mock: () => ({
        ticketId: Date.now(),
        message: '已收到，我们会在两个工作日内查看',
      }),
      empty: () => {
        throw new Error('后端尚未就绪，暂时无法提交反馈')
      },
      api: () => http.post<FeedbackResult>('/api/feedback', payload),
      delay: 480,
    })
  },
}
