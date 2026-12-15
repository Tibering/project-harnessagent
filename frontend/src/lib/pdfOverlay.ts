export type OverlayKind = 'text' | 'title' | 'table' | 'image' | 'formula' | 'other'

export interface LayoutBlockSource {
  block_bbox?: number[]
  block_label?: string
  block_content?: string
}

export interface LayoutPageSource {
  prunedResult?: {
    width?: number
    height?: number
    parsing_res_list?: LayoutBlockSource[]
  }
}

/** 归一化到 0~1，PDF 预览按百分比定位，跟缩放/翻页无关。 */
export interface PdfOverlayBox {
  page: number
  x: number
  y: number
  width: number
  height: number
  label?: string
  kind?: OverlayKind
}

function clamp(value: number): number {
  return Math.min(1, Math.max(0, value))
}

export function overlayKind(label?: string): OverlayKind {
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
    label === 'figure_table_chart_title'
  ) {
    return 'title'
  }
  return 'text'
}

/** 把 PP-StructureV3 的 parsing_res_list 按页转换成前端叠加框。 */
export function buildLayoutOverlays(pages: LayoutPageSource[]): PdfOverlayBox[] {
  const overlays: PdfOverlayBox[] = []
  pages.forEach((page, pageIndex) => {
    const width = page.prunedResult?.width ?? 0
    const height = page.prunedResult?.height ?? 0
    if (width <= 0 || height <= 0) {
      return
    }
    for (const block of page.prunedResult?.parsing_res_list ?? []) {
      const bbox = block.block_bbox
      if (!bbox || bbox.length < 4) {
        continue
      }
      const x1 = clamp(bbox[0] / width)
      const y1 = clamp(bbox[1] / height)
      const x2 = clamp(bbox[2] / width)
      const y2 = clamp(bbox[3] / height)
      if (x2 <= x1 || y2 <= y1) {
        continue
      }
      overlays.push({
        page: pageIndex + 1,
        x: x1,
        y: y1,
        width: x2 - x1,
        height: y2 - y1,
        label: block.block_label,
        kind: overlayKind(block.block_label),
      })
    }
  })
  return overlays
}
