import { http, type ApiEnvelope } from '@/lib/http'

export interface ApiProcessingProfile {
  code: string
  name: string
  latestRevision: number
  createdAt: string
}

export interface ApiProfileVersion {
  code: string
  revision: number
  checksum: string
  configuration: string
  createdAt: string
  createdBy: string
}

export type RunStatus = 'pending' | 'running' | 'succeeded' | 'partial' | 'failed'
export type RunItemStatus = 'pending' | 'running' | 'succeeded' | 'failed'

export interface ApiRunItem {
  fileId: string
  fileName: string | null
  status: RunItemStatus
  stage: string | null
  attempt: number
  maxAttempts: number
  generation: number | null
  chunkCount: number | null
  failureReason: string | null
}

export interface ApiRun {
  id: string
  status: RunStatus
  profileCode: string
  revision: number
  fileCount: number
  totalBytes: number
  createdAt: string
  finishedAt: string | null
  items: ApiRunItem[]
}

/** 流程版本里的限额；缺少字段说明配置不完整，由后端拒绝，前端只做展示与预校验。 */
export interface ProfileLimits {
  batchBytes: number
  maxAttempts: number
}

export async function fetchProfiles(): Promise<ApiProcessingProfile[]> {
  const { data } = await http.get<ApiEnvelope<ApiProcessingProfile[]>>('/processing/profiles')
  return data.data
}

export async function fetchProfileVersion(
  code: string,
  revision: number,
): Promise<ApiProfileVersion> {
  const { data } = await http.get<ApiEnvelope<ApiProfileVersion>>(
    `/processing/profiles/${encodeURIComponent(code)}/versions/${revision}`,
  )
  return data.data
}

export async function createRun(input: {
  profileCode: string
  revision: number
  fileIds: string[]
}): Promise<ApiRun> {
  const { data } = await http.post<ApiEnvelope<ApiRun>>('/processing/runs', input)
  return data.data
}

export async function fetchRun(id: string): Promise<ApiRun> {
  const { data } = await http.get<ApiEnvelope<ApiRun>>(`/processing/runs/${id}`)
  return data.data
}

export function readLimits(configuration: string): ProfileLimits | null {
  try {
    const parsed = JSON.parse(configuration) as { limits?: Partial<ProfileLimits> }
    const batchBytes = parsed.limits?.batchBytes
    const maxAttempts = parsed.limits?.maxAttempts
    if (typeof batchBytes !== 'number' || typeof maxAttempts !== 'number') {
      return null
    }
    return { batchBytes, maxAttempts }
  } catch {
    return null
  }
}

export function isTerminal(status: RunStatus): boolean {
  return status === 'succeeded' || status === 'partial' || status === 'failed'
}
