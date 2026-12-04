// @vitest-environment jsdom

import { afterEach, describe, expect, it, vi } from 'vitest'
import { downloadMarkdownFile, markdownDownloadName, renderMarkdown } from './markdown'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('markdown helpers', () => {
  it('renders headings and lists as readable HTML', () => {
    const html = renderMarkdown('# Report\n\n- first\n- second')

    expect(html).toContain('<h1>Report</h1>')
    expect(html).toContain('<ul>')
    expect(html).toContain('<li>first</li>')
    expect(html).toContain('<li>second</li>')
  })

  it('removes active HTML and dangerous links from untrusted Markdown', () => {
    const html = renderMarkdown(
      '# Report\n\n<script>alert(1)</script>\n\n<img src="x" onerror="alert(1)">\n\n[run](javascript:alert(1))',
    )

    expect(html).not.toContain('<script')
    expect(html).not.toContain('onerror')
    expect(html).not.toContain('javascript:')
  })

  it('replaces only the final source extension with md', () => {
    expect(markdownDownloadName('aqs.pdf')).toBe('aqs.md')
    expect(markdownDownloadName('report.final.v2.pdf')).toBe('report.final.v2.md')
    expect(markdownDownloadName('README')).toBe('README.md')
  })

  it('downloads the Markdown content using the requested filename', () => {
    vi.stubGlobal('URL', {
      createObjectURL: vi.fn(() => 'blob:markdown'),
      revokeObjectURL: vi.fn(),
    })
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      expect(this.download).toBe('report.md')
      expect(this.href).toBe('blob:markdown')
    })

    downloadMarkdownFile('# Report', 'report.md')

    expect(HTMLAnchorElement.prototype.click).toHaveBeenCalledOnce()
  })
})
