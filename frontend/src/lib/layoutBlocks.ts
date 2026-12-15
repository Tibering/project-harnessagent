export const BLOCK_LABELS: Record<string, string> = {
  text: '正文',
  content: '内容',
  abstract: '摘要',
  doc_title: '文档标题',
  paragraph_title: '段落标题',
  table: '表格',
  table_title: '表格标题',
  figure_title: '图片标题',
  figure_table_chart_title: '图表标题',
  image: '图片',
  figure: '图片',
  chart: '图表',
  formula: '公式',
  formula_number: '公式编号',
  reference: '参考文献',
  reference_content: '参考文献',
  header: '页眉',
  footer: '页脚',
  number: '页码',
  footnote: '脚注',
  aside_text: '侧注',
  algorithm: '算法',
  seal: '印章',
}

export type BlockCategory = 'text' | 'title' | 'table' | 'formula' | 'image' | 'other'

const MAX_ORDER = Number.MAX_SAFE_INTEGER

function blockOrder(block: { block_order?: number }): number {
  return typeof block.block_order === 'number' && Number.isFinite(block.block_order)
    ? block.block_order
    : MAX_ORDER
}

function blockTop(block: { block_bbox?: number[] }): number {
  return block.block_bbox?.[1] ?? MAX_ORDER
}

function blockLeft(block: { block_bbox?: number[] }): number {
  return block.block_bbox?.[0] ?? MAX_ORDER
}

/** 页内顺序：block_order 优先，再用 bbox 的 top/left 兜底。 */
export function sortLayoutBlocks<T extends { block_order?: number; block_bbox?: number[] }>(
  blocks: T[],
): T[] {
  return [...blocks].sort(
    (a, b) =>
      blockOrder(a) - blockOrder(b) ||
      blockTop(a) - blockTop(b) ||
      blockLeft(a) - blockLeft(b),
  )
}

export function blockLabel(label?: string): string {
  return label ? (BLOCK_LABELS[label] ?? label) : '内容'
}

export function blockCategory(label?: string): BlockCategory {
  if (!label) {
    return 'other'
  }
  if (label === 'table') {
    return 'table'
  }
  if (label === 'formula' || label === 'formula_number') {
    return 'formula'
  }
  if (label === 'image' || label === 'figure' || label === 'chart') {
    return 'image'
  }
  if (
    label === 'doc_title' ||
    label === 'paragraph_title' ||
    label === 'table_title' ||
    label === 'figure_title' ||
    label === 'figure_table_chart_title' ||
    label === 'chart_title'
  ) {
    return 'title'
  }
  if (
    label === 'text' ||
    label === 'content' ||
    label === 'abstract' ||
    label === 'reference' ||
    label === 'reference_content' ||
    label === 'footnote' ||
    label === 'aside_text' ||
    label === 'algorithm'
  ) {
    return 'text'
  }
  return 'other'
}

/** 表格 block 的 content 是 HTML；只读文本节点，不执行脚本。 */
export function blockRows(content?: string): string[][] {
  if (!content || typeof DOMParser === 'undefined') {
    return []
  }
  const doc = new DOMParser().parseFromString(content, 'text/html')
  return [...doc.querySelectorAll('tr')].map((row) =>
    [...row.querySelectorAll('th,td')].map((cell) => cell.textContent?.trim() ?? ''),
  )
}
