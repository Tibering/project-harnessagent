import { ref } from 'vue'
import { defineStore } from 'pinia'
import {
  deleteFile,
  fetchChunks,
  fetchFile,
  fetchFiles,
  purgeFile,
  restoreFile,
  uploadFile,
  type ApiChunk,
  type ApiFile,
  type ListParams,
} from '@/api/files'
import type { FileChunk, FileItem } from '@/mocks/files'

function toItem(row: ApiFile): FileItem {
  return {
    id: row.id,
    name: row.name,
    type: row.type,
    sizeBytes: row.sizeBytes,
    uploader: row.uploader,
    status: row.status,
    references: row.references,
    referencedBy: row.referencedBy ?? [],
    chunkCount: row.chunkCount,
    createdAt: row.createdAt,
    lastOperator: row.lastOperator,
    lastOperatedAt: row.lastOperatedAt,
    deletedAt: row.deletedAt,
    failureReason: row.failureReason,
    chunks: [],
  }
}

function toChunk(row: ApiChunk): FileChunk {
  return {
    id: row.id,
    index: row.index,
    tokens: row.tokens,
    text: row.text,
    vectorized: row.vectorized,
  }
}

function isProcessingStatus(status: string): boolean {
  return status === 'chunking' || status === 'embedding'
}

export interface UploadSummary {
  added: number
  reused: number
  errors: string[]
}

export const useFilesStore = defineStore('files', () => {
  const files = ref<FileItem[]>([])
  const total = ref(0)
  const counts = ref({ active: 0, trash: 0 })
  const loading = ref(false)
  const detail = ref<FileItem | null>(null)
  const chunks = ref<FileChunk[]>([])
  const chunkTotal = ref(0)

  function isProcessing(file: FileItem): boolean {
    return isProcessingStatus(file.status)
  }

  async function load(params: ListParams): Promise<void> {
    loading.value = true
    try {
      const page = await fetchFiles(params)
      files.value = page.items.map(toItem)
      total.value = page.total
    } finally {
      loading.value = false
    }
  }

  async function refreshCounts(): Promise<void> {
    const [active, trash] = await Promise.all([
      fetchFiles({ view: 'active', page: 1, size: 1 }),
      fetchFiles({ view: 'trash', page: 1, size: 1 }),
    ])
    counts.value = { active: active.total, trash: trash.total }
  }

  async function loadDetail(id: string, page = 1, size = 5): Promise<void> {
    const [file, chunkPage] = await Promise.all([
      fetchFile(id),
      fetchChunks(id, page, size),
    ])
    detail.value = toItem(file)
    chunks.value = chunkPage.items.map(toChunk)
    chunkTotal.value = chunkPage.total
  }

  async function loadChunks(id: string, page: number, size = 5): Promise<void> {
    const chunkPage = await fetchChunks(id, page, size)
    chunks.value = chunkPage.items.map(toChunk)
    chunkTotal.value = chunkPage.total
  }

  function clearDetail(): void {
    detail.value = null
    chunks.value = []
    chunkTotal.value = 0
  }

  async function uploadFiles(input: File[]): Promise<UploadSummary> {
    let added = 0
    let reused = 0
    const errors: string[] = []
    for (const file of input) {
      try {
        const result = await uploadFile(file)
        if (result.deduplicated) {
          reused += 1
        } else {
          added += 1
        }
      } catch (error) {
        const message = error instanceof Error ? error.message : '上传失败'
        errors.push(`${file.name}：${message}`)
      }
    }
    return { added, reused, errors }
  }

  async function remove(file: FileItem): Promise<void> {
    await deleteFile(file.id)
  }

  async function restore(file: FileItem): Promise<void> {
    await restoreFile(file.id)
  }

  async function purge(file: FileItem): Promise<void> {
    await purgeFile(file.id)
  }

  return {
    files,
    total,
    counts,
    loading,
    detail,
    chunks,
    chunkTotal,
    isProcessing,
    load,
    refreshCounts,
    loadDetail,
    loadChunks,
    clearDetail,
    uploadFiles,
    remove,
    restore,
    purge,
  }
})
