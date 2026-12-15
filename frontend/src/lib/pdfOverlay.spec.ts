import { describe, expect, it } from 'vitest'
import { buildLayoutOverlays, overlayKind } from './pdfOverlay'

describe('buildLayoutOverlays', () => {
  it('把 block_bbox 归一化到页面比例', () => {
    const overlays = buildLayoutOverlays([
      {
        prunedResult: {
          width: 100,
          height: 200,
          parsing_res_list: [
            { block_label: 'text', block_bbox: [10, 20, 50, 40] },
            { block_label: 'table', block_bbox: [0, 0, 100, 100] },
          ],
        },
      },
    ])

    expect(overlays).toHaveLength(2)
    expect(overlays[0]).toMatchObject({
      page: 1,
      x: 0.1,
      y: 0.1,
      width: 0.4,
      height: 0.1,
      kind: 'text',
    })
    expect(overlays[1].kind).toBe('table')
  })

  it('跳过缺失尺寸或非法 bbox', () => {
    const overlays = buildLayoutOverlays([
      { prunedResult: { width: 0, height: 0, parsing_res_list: [{ block_bbox: [0, 0, 1, 1] }] } },
      { prunedResult: { width: 10, height: 10, parsing_res_list: [{ block_bbox: [5, 5, 5, 8] }] } },
    ])

    expect(overlays).toHaveLength(0)
  })

  it('按标签归类区域', () => {
    expect(overlayKind('table')).toBe('table')
    expect(overlayKind('formula')).toBe('formula')
    expect(overlayKind('image')).toBe('image')
    expect(overlayKind('doc_title')).toBe('title')
    expect(overlayKind('abstract')).toBe('text')
  })
})
