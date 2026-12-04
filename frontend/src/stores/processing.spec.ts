import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useProcessingStore } from './processing'
import * as api from '@/api/processing'
import type { ApiRun } from '@/api/processing'

vi.mock('@/api/processing', async () => {
  const actual = await vi.importActual<typeof import('@/api/processing')>('@/api/processing')
  return {
    ...actual,
    fetchProfiles: vi.fn(),
    fetchProfileVersion: vi.fn(),
    createRun: vi.fn(),
    fetchRun: vi.fn(),
  }
})

function apiRun(overrides: Partial<ApiRun> = {}): ApiRun {
  return {
    id: 'run-1',
    status: 'pending',
    profileCode: 'pdf-generic',
    revision: 2,
    fileCount: 1,
    totalBytes: 1024,
    createdAt: '2026-12-04 10:00',
    finishedAt: null,
    items: [
      {
        fileId: 'f-1',
        fileName: 'report.pdf',
        status: 'pending',
        stage: null,
        attempt: 0,
        maxAttempts: 3,
        generation: null,
        chunkCount: null,
        failureReason: null,
      },
    ],
    ...overrides,
  }
}

describe('processing store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('加载方案列表', async () => {
    vi.mocked(api.fetchProfiles).mockResolvedValue([
      { code: 'pdf-generic', name: 'PDF 通用', latestRevision: 3, createdAt: '2026-12-04 09:00' },
    ])

    const store = useProcessingStore()
    await store.loadProfiles()

    expect(store.profiles).toHaveLength(1)
    expect(store.profiles[0]).toMatchObject({ code: 'pdf-generic', latestRevision: 3 })
    expect(store.loadingProfiles).toBe(false)
  })

  it('提交时把文件与版本原样传给接口', async () => {
    vi.mocked(api.createRun).mockResolvedValue(apiRun())

    const store = useProcessingStore()
    await store.submit(['f-1', 'f-2'], 'pdf-generic', 2)

    expect(api.createRun).toHaveBeenCalledWith({
      profileCode: 'pdf-generic',
      revision: 2,
      fileIds: ['f-1', 'f-2'],
    })
    expect(store.run?.id).toBe('run-1')
    expect(store.submitting).toBe(false)
  })

  it('轮询后更新状态并判断终态', async () => {
    vi.mocked(api.createRun).mockResolvedValue(apiRun())
    vi.mocked(api.fetchRun).mockResolvedValue(apiRun({ status: 'partial', finishedAt: '2026-12-04 10:01' }))

    const store = useProcessingStore()
    await store.submit(['f-1'], 'pdf-generic', 2)
    expect(store.isFinished()).toBe(false)

    await store.refresh()

    expect(store.run?.status).toBe('partial')
    expect(store.isFinished()).toBe(true)
  })

  it('读取版本配置并解析批次限额', async () => {
    vi.mocked(api.fetchProfileVersion).mockResolvedValue({
      code: 'pdf-generic',
      revision: 2,
      checksum: 'abc',
      configuration: JSON.stringify({
        limits: { batchBytes: 104857600, maxAttempts: 3 },
      }),
      createdAt: '2026-12-04 09:00',
      createdBy: 'alice',
    })

    const store = useProcessingStore()
    const version = await store.loadVersion('pdf-generic', 2)

    expect(api.fetchProfileVersion).toHaveBeenCalledWith('pdf-generic', 2)
    expect(version.revision).toBe(2)
    expect(api.readLimits(version.configuration)).toEqual({
      batchBytes: 104857600,
      maxAttempts: 3,
    })
  })

  it('配置缺少限额时返回 null，不猜默认值', () => {
    expect(api.readLimits(JSON.stringify({ limits: { batchBytes: 10 } }))).toBeNull()
    expect(api.readLimits('not-json')).toBeNull()
  })

  it('重置后清空运行与版本', async () => {
    vi.mocked(api.createRun).mockResolvedValue(apiRun())

    const store = useProcessingStore()
    await store.submit(['f-1'], 'pdf-generic', 2)
    store.reset()

    expect(store.run).toBeNull()
    expect(store.version).toBeNull()
  })
})
