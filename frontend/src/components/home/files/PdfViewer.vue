<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import * as pdfjsLib from 'pdfjs-dist'
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url'
import type { PDFDocumentLoadingTask, PDFDocumentProxy, PageViewport, RenderTask } from 'pdfjs-dist'
import Button from '@/components/ui/button/Button.vue'
import { fetchFileContent } from '@/api/files'
import { PDF_VIEWER } from '@/config/pdfViewer'
import type { PdfOverlayBox } from '@/lib/pdfOverlay'

pdfjsLib.GlobalWorkerOptions.workerSrc = workerUrl

const props = withDefaults(
  defineProps<{
    fileId: string
    fileName?: string
    overlays?: PdfOverlayBox[]
    showOverlays?: boolean
  }>(),
  { showOverlays: true, fileName: '', overlays: () => [] },
)

const containerRef = ref<HTMLElement | null>(null)
const canvasRef = ref<HTMLCanvasElement | null>(null)
const containerWidth = ref(0)
const page = ref(1)
const pageInput = ref(1)
const numPages = ref(0)
const zoom = ref(1)
const loading = ref(false)
const error = ref('')
const viewport = shallowRef<PageViewport | null>(null)

const pdfDoc = shallowRef<PDFDocumentProxy | null>(null)
const loadingTask = shallowRef<PDFDocumentLoadingTask | null>(null)
let renderTask: RenderTask | null = null
let loadToken = 0
let renderSeq = 0
let resizeObserver: ResizeObserver | null = null
let resizeTimer: ReturnType<typeof setTimeout> | undefined

const zoomPercent = computed(() => `${Math.round(zoom.value * 100)}%`)
const canPrev = computed(() => page.value > 1)
const canNext = computed(() => numPages.value > 0 && page.value < numPages.value)
const pageOverlays = computed(() =>
  (props.overlays ?? []).filter((box) => box.page === page.value),
)

function boxStyle(box: PdfOverlayBox): Record<string, string> {
  return {
    left: `${box.x * 100}%`,
    top: `${box.y * 100}%`,
    width: `${box.width * 100}%`,
    height: `${box.height * 100}%`,
  }
}

function boxClass(box: PdfOverlayBox): string {
  switch (box.kind) {
    case 'table':
      return 'border-amber-500/80 bg-amber-400/10'
    case 'image':
      return 'border-violet-500/80 bg-violet-400/10'
    case 'formula':
      return 'border-emerald-500/80 bg-emerald-400/10'
    case 'title':
      return 'border-cyan-500/80 bg-cyan-400/10'
    default:
      return 'border-sky-500/70 bg-sky-400/10'
  }
}

function clampPage(value: number): number {
  return Math.min(Math.max(1, value), Math.max(1, numPages.value))
}

async function destroyPdf(): Promise<void> {
  renderSeq++
  renderTask?.cancel()
  renderTask = null
  const task = loadingTask.value
  loadingTask.value = null
  pdfDoc.value = null
  viewport.value = null
  numPages.value = 0
  if (task) {
    try {
      await task.destroy()
    } catch {
      // 已销毁
    }
  }
}

async function loadPdf(): Promise<void> {
  const token = ++loadToken
  loading.value = true
  error.value = ''
  await destroyPdf()
  try {
    const data = await fetchFileContent(props.fileId)
    if (token !== loadToken) {
      return
    }
    const task = pdfjsLib.getDocument({ data, wasmUrl: '/pdfjs/wasm/' })
    loadingTask.value = task
    const doc = await task.promise
    if (token !== loadToken) {
      await task.destroy()
      return
    }
    pdfDoc.value = doc
    numPages.value = doc.numPages
    page.value = 1
    pageInput.value = 1
    await renderPage()
  } catch (cause) {
    if (token === loadToken) {
      error.value = cause instanceof Error ? cause.message : 'PDF 加载失败'
    }
  } finally {
    if (token === loadToken) {
      loading.value = false
    }
  }
}

async function renderPage(): Promise<void> {
  const doc = pdfDoc.value
  const canvas = canvasRef.value
  if (!doc || !canvas) {
    return
  }
  const width = Math.max(PDF_VIEWER.minRenderWidth, containerWidth.value - PDF_VIEWER.renderPadding)
  const seq = ++renderSeq
  renderTask?.cancel()
  renderTask = null
  try {
    const pdfPage = await doc.getPage(page.value)
    if (seq !== renderSeq || pdfDoc.value !== doc) {
      return
    }
    const unscaled = pdfPage.getViewport({ scale: 1 })
    const fitScale = width / unscaled.width
    const scale = Math.min(
      PDF_VIEWER.maxRenderScale,
      Math.max(PDF_VIEWER.minRenderScale, fitScale * zoom.value),
    )
    const current = pdfPage.getViewport({ scale })
    viewport.value = current

    const ratio = Math.min(window.devicePixelRatio || 1, PDF_VIEWER.maxDevicePixelRatio)
    canvas.width = Math.floor(current.width * ratio)
    canvas.height = Math.floor(current.height * ratio)
    canvas.style.width = `${current.width}px`
    canvas.style.height = `${current.height}px`

    const task = pdfPage.render({
      canvas,
      viewport: current,
      transform: ratio === 1 ? undefined : [ratio, 0, 0, ratio, 0, 0],
    })
    renderTask = task
    await task.promise
  } catch (cause) {
    if (cause instanceof Error && cause.name === 'RenderingCancelledException') {
      return
    }
    error.value = '当前页渲染失败'
  } finally {
    if (seq === renderSeq) {
      renderTask = null
    }
  }
}

function goTo(target: number): void {
  const next = clampPage(target)
  page.value = next
  pageInput.value = next
  void renderPage()
}

function jumpToPage(): void {
  if (!Number.isFinite(pageInput.value)) {
    pageInput.value = page.value
    return
  }
  goTo(Math.trunc(pageInput.value))
}

function changeZoom(delta: number): void {
  zoom.value = Math.min(
    PDF_VIEWER.maxZoom,
    Math.max(PDF_VIEWER.minZoom, Math.round((zoom.value + delta) * 100) / 100),
  )
}

function measure(): void {
  const width = containerRef.value?.clientWidth ?? 0
  if (width <= 0 || Math.abs(width - containerWidth.value) < 2) {
    return
  }
  containerWidth.value = width
  if (resizeTimer) {
    clearTimeout(resizeTimer)
  }
  resizeTimer = setTimeout(() => {
    void renderPage()
  }, PDF_VIEWER.resizeDebounceMs)
}

watch(zoom, () => {
  void renderPage()
})

watch(
  () => props.fileId,
  () => {
    zoom.value = 1
    void loadPdf()
  },
)

onMounted(async () => {
  await nextTick()
  measure()
  if (containerRef.value) {
    resizeObserver = new ResizeObserver(() => measure())
    resizeObserver.observe(containerRef.value)
  }
  await loadPdf()
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  if (resizeTimer) {
    clearTimeout(resizeTimer)
  }
  void destroyPdf()
})
</script>

<template>
  <div
    ref="containerRef"
    class="space-y-3"
  >
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="flex items-center gap-2">
        <Button
          variant="secondary"
          size="sm"
          :disabled="!canPrev || loading"
          aria-label="上一页"
          @click="goTo(page - 1)"
        >
          上一页
        </Button>
        <label class="flex items-center gap-1 text-xs text-slate-500">
          <input
            v-model.number="pageInput"
            type="number"
            min="1"
            :max="numPages || 1"
            class="h-8 w-16 rounded-md border border-slate-300 bg-white px-2 text-center text-sm tabular-nums text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2"
            aria-label="跳转页码"
            @keyup.enter="jumpToPage"
            @blur="jumpToPage"
          >
          <span class="tabular-nums">/ {{ numPages || '—' }} 页</span>
        </label>
        <Button
          variant="secondary"
          size="sm"
          :disabled="!canNext || loading"
          aria-label="下一页"
          @click="goTo(page + 1)"
        >
          下一页
        </Button>
      </div>

      <div class="flex items-center gap-1">
        <Button
          variant="ghost"
          size="sm"
          :disabled="zoom <= PDF_VIEWER.minZoom || loading"
          aria-label="缩小"
          @click="changeZoom(-PDF_VIEWER.zoomStep)"
        >
          −
        </Button>
        <span class="w-12 text-center text-xs tabular-nums text-slate-500">{{ zoomPercent }}</span>
        <Button
          variant="ghost"
          size="sm"
          :disabled="zoom >= PDF_VIEWER.maxZoom || loading"
          aria-label="放大"
          @click="changeZoom(PDF_VIEWER.zoomStep)"
        >
          +
        </Button>
        <Button
          variant="secondary"
          size="sm"
          :disabled="loading"
          @click="zoom = 1"
        >
          适宽
        </Button>
      </div>
    </div>

    <div class="relative overflow-auto rounded-lg border border-slate-200 bg-slate-100 p-2">
      <div
        class="relative mx-auto"
        :style="{ width: viewport ? `${viewport.width}px` : '100%' }"
      >
        <canvas
          ref="canvasRef"
          class="block rounded-sm bg-white shadow-sm"
          :aria-label="fileName ? `${fileName} 第 ${page} 页` : `PDF 第 ${page} 页`"
        />
        <div
          v-if="showOverlays && pageOverlays.length > 0"
          class="pointer-events-none absolute inset-0"
          aria-hidden="true"
        >
          <div
            v-for="(box, index) in pageOverlays"
            :key="index"
            class="absolute rounded-[2px] border"
            :class="boxClass(box)"
            :style="boxStyle(box)"
          />
        </div>
      </div>

      <div
        v-if="loading"
        class="absolute inset-0 flex items-center justify-center rounded-lg bg-white/70 text-sm text-slate-500"
      >
        PDF 加载中…
      </div>
      <div
        v-else-if="error"
        class="absolute inset-0 flex items-center justify-center rounded-lg bg-white/80 p-4 text-center text-sm text-slate-600"
      >
        {{ error }}
      </div>
    </div>
  </div>
</template>
