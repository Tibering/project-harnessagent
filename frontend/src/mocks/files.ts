export type FileStatus = 'pending' | 'chunking' | 'chunked' | 'embedding' | 'ready' | 'failed'
export type FileType = 'txt' | 'md' | 'pdf' | 'docx'

export interface FileChunk {
  id: string
  index: number
  tokens: number
  text: string
  vectorized: boolean
}

export interface FileItem {
  id: string
  name: string
  type: FileType
  sizeBytes: number
  uploader: string
  status: FileStatus
  /** 被多少个知识库引用；知识库模块接入前恒为 0。 */
  references: number
  referencedBy: string[]
  chunkCount: number
  createdAt: string
  /** 最后一次状态变更的操作人与时间。 */
  lastOperator: string
  lastOperatedAt: string
  /** 软删时间；为空表示有效。 */
  deletedAt?: string
  failureReason?: string
  chunks: FileChunk[]
}

export const ACCEPTED_TYPES: FileType[] = ['txt', 'md', 'pdf', 'docx']
export const MAX_FILE_BYTES = 20 * 1024 * 1024

export const STATUS_META: Record<
  FileStatus,
  { label: string; tone: 'info' | 'success' | 'warning' | 'danger' | 'neutral' }
> = {
  pending: { label: '未处理', tone: 'neutral' },
  chunking: { label: '分片中', tone: 'warning' },
  chunked: { label: '已分片', tone: 'info' },
  embedding: { label: '向量化中', tone: 'warning' },
  ready: { label: '已就绪', tone: 'success' },
  failed: { label: '失败', tone: 'danger' },
}

export function formatSize(bytes: number): string {
  if (bytes < 1024) {
    return `${bytes} B`
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KB`
  }
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

export function extensionOf(name: string): string {
  const parts = name.split('.')
  return parts.length > 1 ? (parts.pop() ?? '').toLowerCase() : ''
}
