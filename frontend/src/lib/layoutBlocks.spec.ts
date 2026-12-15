import { describe, expect, it } from 'vitest'
import { sortLayoutBlocks } from './layoutBlocks'

describe('sortLayoutBlocks', () => {
  it('按 block_order 排序，order 相同按 top/left', () => {
    const blocks = [
      { id: 'a', block_order: 5, block_bbox: [10, 10, 20, 20] },
      { id: 'b', block_order: 1, block_bbox: [20, 100, 30, 110] },
      { id: 'c', block_order: 1, block_bbox: [30, 10, 40, 20] },
      { id: 'd', block_order: 0, block_bbox: [50, 50, 60, 60] },
    ]

    expect(sortLayoutBlocks(blocks).map((block) => block.id)).toEqual(['d', 'c', 'b', 'a'])
  })

  it('缺失 order 的块排到最后', () => {
    const blocks = [
      { id: 'no-order', block_bbox: [0, 0, 10, 10] },
      { id: 'with-order', block_order: 2, block_bbox: [20, 20, 30, 30] },
    ]

    expect(sortLayoutBlocks(blocks).map((block) => block.id)).toEqual(['with-order', 'no-order'])
  })
})
