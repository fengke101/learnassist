import { http } from '../client'
import { DATA_SOURCE, pick } from '../config'
import type { AiArtifact } from '@/types/models'

/**
 * AI 产物（对话中生成的学习文件 / 文档总结 / 练习卷）。
 * 正文只在详情接口返回；列表/消息里只有元数据。
 */
export const artifactApi = {
  detail(id: number): Promise<AiArtifact> {
    return pick<AiArtifact>({
      mock: () => {
        throw new Error('演示模式不支持查看 AI 文件')
      },
      empty: () => {
        throw new Error('后端尚未就绪，暂时无法查看文件')
      },
      api: () => http.get<AiArtifact>(`/api/artifacts/${id}`),
      delay: 200,
    })
  },

  /** 下载：blob 接收后触发浏览器下载（token 由 axios 拦截器注入） */
  async download(id: number, filename: string): Promise<void> {
    if (DATA_SOURCE !== 'api') {
      throw new Error('后端尚未就绪，暂时无法下载文件')
    }
    const blob = await http.get<Blob>(`/api/artifacts/${id}/download`, undefined, {
      responseType: 'blob',
    })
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
