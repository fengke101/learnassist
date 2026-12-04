import { http } from '../client'
import { pick } from '../config'

export interface HealthInfo {
  status: string
  service: string
  version: string
}

export const healthApi = {
  /** 探测后端连通性。empty 模式不发请求，直接返回离线状态 */
  check(): Promise<HealthInfo> {
    return pick<HealthInfo>({
      mock: () => ({ status: 'UP', service: 'learnassist-backend', version: '0.1.0' }),
      empty: () => ({ status: 'OFFLINE', service: 'learnassist-backend', version: '0.1.0' }),
      api: () => http.get<HealthInfo>('/api/health'),
      delay: 120,
    })
  },
}
