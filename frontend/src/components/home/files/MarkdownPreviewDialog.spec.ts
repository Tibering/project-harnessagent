// @vitest-environment jsdom

import { createApp } from 'vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchMarkdown } from '@/api/files'
import MarkdownPreviewDialog from './MarkdownPreviewDialog.vue'

vi.mock('@/api/files', () => ({ fetchMarkdown: vi.fn() }))

describe('MarkdownPreviewDialog', () => {
  let app: ReturnType<typeof createApp> | null = null
  let host: HTMLDivElement | null = null

  afterEach(() => {
    app?.unmount()
    host?.remove()
    app = null
    host = null
    vi.clearAllMocks()
  })

  it('fetches the document and shows sanitized rendered Markdown with download action', async () => {
    vi.mocked(fetchMarkdown).mockResolvedValue({
      filename: 'report.md',
      content: '# Report\n\nReadable text\n\n<script>alert(1)</script>',
    })
    host = document.createElement('div')
    document.body.appendChild(host)
    app = createApp(MarkdownPreviewDialog, {
      open: true,
      file: { id: 'file-1', name: 'report.pdf' },
    })
    app.mount(host)

    await vi.waitFor(() => {
      expect(host?.querySelector('.markdown-preview h1')?.textContent).toBe('Report')
    })

    expect(fetchMarkdown).toHaveBeenCalledWith('file-1')
    expect(host.querySelector('.markdown-preview')?.textContent).toContain('Readable text')
    expect(host.querySelector('.markdown-preview script')).toBeNull()
    expect(Array.from(host.querySelectorAll('button')).some((button) =>
      button.textContent?.includes('下载 .md'),
    )).toBe(true)
  })
})
