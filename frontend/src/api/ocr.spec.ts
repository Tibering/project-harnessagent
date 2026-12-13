import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/lib/http'
import { fetchOcrJob, submitOcr, type OcrJob } from './ocr'

vi.mock('@/lib/http', () => ({
  http: {
    get: vi.fn(),
    post: vi.fn(),
  },
}))

function ocrJob(overrides: Partial<OcrJob> = {}): OcrJob {
  return {
    jobId: 'job-1',
    fileId: 'file-1',
    fileName: 'paper.pdf',
    ext: 'pdf',
    status: 'queued',
    createdAt: '2026-12-13 18:00',
    ...overrides,
  }
}

describe('ocr api', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('提交任务后返回 jobId', async () => {
    vi.mocked(http.post).mockResolvedValue({
      data: { code: 0, message: 'ok', data: ocrJob() },
    } as never)

    const job = await submitOcr('file-1')

    expect(http.post).toHaveBeenCalledWith('/ocr/files/file-1', undefined, {
      timeout: 60_000,
    })
    expect(job.jobId).toBe('job-1')
  })

  it('轮询任务时解包 data', async () => {
    vi.mocked(http.get).mockResolvedValue({
      data: {
        code: 0,
        message: 'ok',
        data: ocrJob({ status: 'succeeded' }),
      },
    } as never)

    const job = await fetchOcrJob('job-1')

    expect(http.get).toHaveBeenCalledWith('/ocr/jobs/job-1')
    expect(job.status).toBe('succeeded')
  })
})
