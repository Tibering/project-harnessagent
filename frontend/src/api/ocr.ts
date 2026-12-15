import { http, type ApiEnvelope } from '@/lib/http'

export type OcrJobStatus = 'queued' | 'running' | 'succeeded' | 'failed'

export interface LayoutBlock {
  block_label?: string
  block_content?: string
  block_bbox?: number[]
  block_id?: number
  block_order?: number
  cropKey?: string
  [key: string]: unknown
}

export interface LayoutPageResult {
  prunedResult?: {
    parsing_res_list?: LayoutBlock[]
    width?: number
    height?: number
    [key: string]: unknown
  }
  markdown?: {
    text?: string
    isStart?: boolean
    isEnd?: boolean
  }
  [key: string]: unknown
}

export interface OcrDataInfo {
  type?: 'pdf' | 'image' | 'tiff'
  numPages?: number
  pages?: Array<{ width: number; height: number }>
}

export interface OcrUpstreamResult {
  logId?: string
  result?: {
    layoutParsingResults?: LayoutPageResult[]
    dataInfo?: OcrDataInfo
  }
  errorCode?: number
  errorMsg?: string
}

export interface OcrJob {
  jobId: string
  fileId: string
  fileName: string
  ext: string
  status: OcrJobStatus
  result?: OcrUpstreamResult | null
  error?: string | null
  createdAt?: string
  startedAt?: string
  finishedAt?: string
}

/** 提交文档解析任务，立即返回 jobId；结果通过 fetchOcrJob 轮询。 */
export async function submitOcr(fileId: string): Promise<OcrJob> {
  const { data } = await http.post<ApiEnvelope<OcrJob>>(
    `/ocr/files/${fileId}`,
    undefined,
    { timeout: 60_000 },
  )
  return data.data
}

export async function fetchOcrJob(jobId: string): Promise<OcrJob> {
  const { data } = await http.get<ApiEnvelope<OcrJob>>(`/ocr/jobs/${jobId}`)
  return data.data
}
