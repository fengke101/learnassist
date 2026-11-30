import { http } from '../client'

export interface HealthInfo {
  status: string
  service: string
  version: string
}

export const healthApi = {
  check: () => http.get<HealthInfo>('/api/health'),
}
