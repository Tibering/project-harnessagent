import DOMPurify from 'dompurify'
import { marked } from 'marked'

/** Render untrusted parsed-document Markdown into sanitized HTML for the preview. */
export function renderMarkdown(source: string): string {
  const parsed = marked.parse(source, { async: false })
  return DOMPurify.sanitize(parsed, { USE_PROFILES: { html: true } })
}

/** Derive a Markdown download name by replacing the source file's final extension. */
export function markdownDownloadName(originalName: string): string {
  const lastDot = originalName.lastIndexOf('.')
  const stem = lastDot > 0 ? originalName.slice(0, lastDot) : originalName
  return `${stem}.md`
}

export function downloadMarkdownFile(content: string, filename: string): void {
  const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.style.display = 'none'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1_000)
}
