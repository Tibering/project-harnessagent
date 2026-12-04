import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useFilesStore } from './files'
import * as api from '@/api/files'
import type { ApiFile } from '@/api/files'

vi.mock('@/api/files', () => ({
  fetchFiles: vi.fn(),
  fetchFile: vi.fn(),
  fetchChunks: vi.fn(),
  uploadFile: vi.fn(),
  deleteFile: vi.fn(),
  restoreFile: vi.fn(),
  purgeFile: vi.fn(),
}))

function apiFile(overrides: Partial<ApiFile> = {}): ApiFile {
  return {
    id: 'f-1',
    name: 'notes.md',
    type: 'md',
    sizeBytes: 10,
    uploader: 'alice',
    status: 'pending',
    references: 0,
    referencedBy: [],
    chunkCount: 0,
    createdAt: '2026-11-25 10:00',
    lastOperator: 'alice',
    lastOperatedAt: '2026-11-25 10:00',
    ...overrides,
  }
}

function asFile(name: string) {
  return { name } as File
}

describe('files store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('加载列表时把接口行映射成页面模型', async () => {
    vi.mocked(api.fetchFiles).mockResolvedValue({
      items: [apiFile({ chunkCount: 3 })],
      page: 1,
      size: 5,
      total: 1,
    })

    const store = useFilesStore()
    await store.load({ view: 'active', page: 1, size: 5 })

    expect(store.total).toBe(1)
    expect(store.files[0]).toMatchObject({
      id: 'f-1',
      type: 'md',
      uploader: 'alice',
      chunkCount: 3,
      references: 0,
    })
  })

  it('上传时聚合新增、去重与失败', async () => {
    vi.mocked(api.uploadFile)
      .mockResolvedValueOnce({ file: apiFile({ id: 'a' }), deduplicated: false })
      .mockResolvedValueOnce({ file: apiFile({ id: 'b' }), deduplicated: true })
      .mockRejectedValueOnce(new Error('文件超过大小限制'))

    const store = useFilesStore()
    const summary = await store.uploadFiles([asFile('a.md'), asFile('b.md'), asFile('c.md')])

    expect(summary).toEqual({
      added: 1,
      reused: 1,
      errors: ['c.md：文件超过大小限制'],
    })
  })

  it('详情同时加载文件与分片，并在关闭时清空', async () => {
    vi.mocked(api.fetchFile).mockResolvedValue(apiFile({ chunkCount: 1 }))
    vi.mocked(api.fetchChunks).mockResolvedValue({
      items: [{ id: 'c-1', index: 1, tokens: 12, text: 'hello', vectorized: false }],
      page: 1,
      size: 5,
      total: 1,
    })

    const store = useFilesStore()
    await store.loadDetail('f-1', 1, 5)

    expect(store.detail?.id).toBe('f-1')
    expect(store.chunks[0]).toMatchObject({ index: 1, text: 'hello', vectorized: false })
    expect(store.chunkTotal).toBe(1)

    store.clearDetail()
    expect(store.detail).toBeNull()
    expect(store.chunks).toHaveLength(0)
  })

  it('处理中的状态判定与删除/恢复/彻底删除委托给接口', async () => {
    const store = useFilesStore()
    const processing = { status: 'chunking' } as never
    const pending = { status: 'pending', id: 'f-1' } as never

    expect(store.isProcessing(processing)).toBe(true)
    expect(store.isProcessing(pending)).toBe(false)

    await store.remove(pending)
    await store.restore(pending)
    await store.purge(pending)

    expect(api.deleteFile).toHaveBeenCalledWith('f-1')
    expect(api.restoreFile).toHaveBeenCalledWith('f-1')
    expect(api.purgeFile).toHaveBeenCalledWith('f-1')
  })
})
