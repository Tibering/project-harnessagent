import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/lib/http'
import {
  deleteParseResult,
  fetchParsePage,
  fetchParseResult,
  fetchParseResults,
  parseArtifactUrl,
  type ParseResultSummary,
} from './parse'

vi.mock('@/lib/http', () => ({
  http: {
    get: vi.fn(),
    delete: vi.fn(),
  },
}))

function summary(overrides: Partial<ParseResultSummary> = {}): ParseResultSummary {
  return {
    id: 'result-1',
    fileId: 'file-1',
    fileName: 'paper.pdf',
    ext: 'pdf',
    jobId: 'job-1',
    generation: 1,
    pageCount: 9,
    blockCount: 711,
    tableCount: 3,
    formulaCount: 2,
    imageCount: 4,
    parserVersion: 'tika-2.9.2/pdfbox-2.0.31',
    createdAt: '2026-12-13 21:00',
    ...overrides,
  }
}

describe('parse api', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('列表直接用 data，不分页', async () => {
    vi.mocked(http.get).mockResolvedValue({
      data: { code: 0, message: 'ok', data: [summary()] },
    } as never)

    const rows = await fetchParseResults('paper')

    expect(http.get).toHaveBeenCalledWith('/parse/results', {
      params: { keyword: 'paper' },
    })
    expect(rows).toHaveLength(1)
  })

  it('详情、页和删除走对应路径', async () => {
    vi.mocked(http.get)
      .mockResolvedValueOnce({ data: { code: 0, message: 'ok', data: { result: summary(), manifest: { pages: [] } } } } as never)
      .mockResolvedValueOnce({ data: { code: 0, message: 'ok', data: { prunedResult: { parsing_res_list: [] } } } } as never)
    vi.mocked(http.delete).mockResolvedValue({
      data: { code: 0, message: 'ok', data: summary() },
    } as never)

    await fetchParseResult('result-1')
    await fetchParsePage('result-1', 3)
    await deleteParseResult('result-1')

    expect(http.get).toHaveBeenNthCalledWith(1, '/parse/results/result-1')
    expect(http.get).toHaveBeenNthCalledWith(2, '/parse/results/result-1/pages/3')
    expect(http.delete).toHaveBeenCalledWith('/parse/results/result-1')
  })

  it('裁剪图 URL 带编码后的 key', () => {
    expect(parseArtifactUrl('result-1', 'default/parse/x/crops/p0001-b0001-table.png'))
      .toBe('/api/parse/results/result-1/artifacts?key=default%2Fparse%2Fx%2Fcrops%2Fp0001-b0001-table.png')
  })
})
