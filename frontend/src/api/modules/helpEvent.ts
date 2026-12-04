import { http } from '../client'
import { pick } from '../config'
import { MOCK_ASSISTANT_PREVIEW } from '../mock/data'
import type { MessageFeedbackPayload } from '@/types/models'

export const helpEventApi = {
  /**
   * 对一条 AI 回答做「有用 / 没用」反馈。
   * 这个反馈会进入干预判定，影响后续的帮助强度。
   */
  feedback(payload: MessageFeedbackPayload): Promise<void> {
    return pick({
      mock: () => {
        // 记录一下，方便在控制台确认调用链
        const m = MOCK_ASSISTANT_PREVIEW.find((x) => x.id === payload.messageId)
        if (m) m.helpLevel = payload.helpful ? 'L1' : 'L3'
        return undefined
      },
      empty: () => {
        throw new Error('后端尚未就绪，暂时无法记录反馈')
      },
      api: () => http.post<void>('/api/help-events/feedback', payload),
      delay: 320,
    })
  },
}
