import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/lib/http'
import { fetchMarkdown } from './files'

vi.mock('@/lib/http', () => ({
  http: {
    get: vi.fn(),
  },
}))

describe('fetchMarkdown', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('fetches Markdown text and decodes the UTF-8 download filename', async () => {
    vi.mocked(http.get).mockResolvedValue({
      data: '# 报告',
      headers: {
        'content-disposition': "attachment; filename*=UTF-8''%E6%8A%A5%E5%91%8A.md",
      },
    } as never)

    const result = await fetchMarkdown('file-1')

    expect(http.get).toHaveBeenCalledWith('/files/file-1/markdown', { responseType: 'text' })
    expect(result).toEqual({ content: '# 报告', filename: '报告.md' })
  })

  it('rejects a Markdown response without a download filename', async () => {
    vi.mocked(http.get).mockResolvedValue({
      data: '# Report',
      headers: {},
    } as never)

    await expect(fetchMarkdown('file-1')).rejects.toThrow('缺少下载文件名')
  })
})
