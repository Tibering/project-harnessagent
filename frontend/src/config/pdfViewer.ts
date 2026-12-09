/** PDF 查看器的尺寸/缩放参数集中在这里。 */
export const PDF_VIEWER = {
  minZoom: 0.5,
  maxZoom: 3,
  zoomStep: 0.25,
  maxDevicePixelRatio: 2,
  minRenderWidth: 240,
  renderPadding: 4,
  minRenderScale: 0.2,
  maxRenderScale: 4,
  resizeDebounceMs: 120,
} as const
