import { http, type ApiEnvelope } from '@/lib/http'
import type { FileStatus, FileType } from '@/mocks/files'

export interface ApiFile {
  id: string
  name: string
  type: FileType
  sizeBytes: number
  uploader: string
  status: FileStatus
  references: number
  referencedBy: string[]
  chunkCount: number
  createdAt: string
  lastOperator: string
  lastOperatedAt: string
  deletedAt?: string
  failureReason?: string
}

export interface PageData<T> {
  items: T[]
  page: number
  size: number
  total: number
}

export interface ApiChunk {
  id: string
  index: number
  tokens: number
  text: string
  vectorized: boolean
}

export interface ListParams {
  view: 'active' | 'trash'
  status?: string
  keyword?: string
  page: number
  size: number
}

export async function fetchFiles(params: ListParams): Promise<PageData<ApiFile>> {
  const { data } = await http.get<ApiEnvelope<PageData<ApiFile>>>('/files', {
    params: {
      view: params.view,
      status: params.status && params.status !== 'all' ? params.status : undefined,
      keyword: params.keyword?.trim() || undefined,
      page: params.page,
      size: params.size,
    },
  })
  return data.data
}

export async function fetchFile(id: string): Promise<ApiFile> {
  const { data } = await http.get<ApiEnvelope<ApiFile>>(`/files/${id}`)
  return data.data
}

export async function fetchChunks(id: string, page: number, size: number): Promise<PageData<ApiChunk>> {
  const { data } = await http.get<ApiEnvelope<PageData<ApiChunk>>>(`/files/${id}/chunks`, {
    params: { page, size },
  })
  return data.data
}

export interface MarkdownDocument {
  content: string
  filename: string
}

export async function fetchMarkdown(id: string): Promise<MarkdownDocument> {
  const { data, headers } = await http.get<string>(`/files/${id}/markdown`, {
    responseType: 'text',
  })
  const disposition = headers['content-disposition']
  const filename = filenameFromContentDisposition(disposition)
  return { content: data, filename }
}

function filenameFromContentDisposition(value: unknown): string {
  if (typeof value !== 'string') {
    throw new Error('Markdown 响应缺少下载文件名')
  }
  const encoded = /filename\*\s*=\s*UTF-8''([^;]+)/i.exec(value)
  if (encoded) {
    try {
      return decodeURIComponent(encoded[1].trim())
    } catch {
      throw new Error('Markdown 下载文件名编码无效')
    }
  }
  const plain = /filename\s*=\s*"?([^";]+)"?/i.exec(value)
  if (plain?.[1]) {
    return plain[1].trim()
  }
  throw new Error('Markdown 响应缺少下载文件名')
}

export async function uploadFile(file: File): Promise<{ file: ApiFile; deduplicated: boolean }> {
  const form = new FormData()
  form.append('file', file, file.name)
  const { data } = await http.post<ApiEnvelope<{ file: ApiFile; deduplicated: boolean }>>(
    '/files',
    form,
    { timeout: 120_000 },
  )
  return data.data
}

export async function deleteFile(id: string): Promise<ApiFile> {
  const { data } = await http.delete<ApiEnvelope<ApiFile>>(`/files/${id}`)
  return data.data
}

export async function restoreFile(id: string): Promise<ApiFile> {
  const { data } = await http.post<ApiEnvelope<ApiFile>>(`/files/${id}/restore`)
  return data.data
}

export async function purgeFile(id: string): Promise<void> {
  await http.post(`/files/${id}/purge`)
}
