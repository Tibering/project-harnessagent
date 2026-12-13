<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, ref, watch } from 'vue'
import {
  ArrowLeft,
  CircleAlert,
  Download,
  Layers,
  Link2,
  Plus,
  ScanText,
  Search,
  Trash2,
  X,
} from 'lucide-vue-next'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import ConfirmDialog from '@/components/ui/confirm/ConfirmDialog.vue'
import Pagination from '@/components/ui/pagination/Pagination.vue'
import { cn } from '@/lib/utils'
import { useFilesStore } from '@/stores/files'
import { fetchOcrJob, submitOcr, type OcrJob } from '@/api/ocr'
import { buildLayoutOverlays } from '@/lib/pdfOverlay'
import FileUploadDrawer from './FileUploadDrawer.vue'

const PdfViewer = defineAsyncComponent(() => import('./PdfViewer.vue'))
import {
  formatSize,
  STATUS_META,
  type FileChunk,
  type FileItem,
  type FileStatus,
} from '@/mocks/files'

type NoticeTone = 'info' | 'success' | 'error'
interface Notice {
  tone: NoticeTone
  text: string
}

const store = useFilesStore()

const keyword = ref('')
const statusFilter = ref<'all' | FileStatus>('all')
const selectedId = ref<string | null>(null)
const uploadOpen = ref(false)
const notice = ref<Notice | null>(null)
const viewMode = ref<'active' | 'trash'>('active')
const uploading = ref(false)
const confirmTarget = ref<{ file: FileItem; action: 'remove' | 'purge' } | null>(null)
const RETENTION_DAYS = 30

const ocrJob = ref<OcrJob | null>(null)
const ocrSubmitting = ref(false)
const ocrError = ref<string | null>(null)
const showOcrOverlays = ref(true)
let ocrTimer: ReturnType<typeof setInterval> | undefined

const layoutPages = computed(() => ocrJob.value?.result?.result?.layoutParsingResults ?? [])
const ocrRunning = computed(
  () => ocrJob.value?.status === 'queued' || ocrJob.value?.status === 'running',
)
const ocrPageCount = computed(() => layoutPages.value.length)
const ocrOverlays = computed(() => buildLayoutOverlays(layoutPages.value))

const BLOCK_LABELS: Record<string, string> = {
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

function blockLabel(label?: string): string {
  return label ? (BLOCK_LABELS[label] ?? label) : '内容'
}

/** 表格 block 的 content 是 HTML，这里只读文本节点，不执行任何脚本。 */
function blockRows(content?: string): string[][] {
  if (!content || typeof DOMParser === 'undefined') {
    return []
  }
  const doc = new DOMParser().parseFromString(content, 'text/html')
  return [...doc.querySelectorAll('tr')].map((row) =>
    [...row.querySelectorAll('th,td')].map((cell) => cell.textContent?.trim() ?? ''),
  )
}

const LIST_PAGE_SIZE = 5
const CHUNK_PAGE_SIZE = 5

const page = ref(1)
const chunkPage = ref(1)

let noticeTimer: ReturnType<typeof setTimeout> | undefined
let loadTimer: ReturnType<typeof setTimeout> | undefined

function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : '请求失败'
}

async function loadList(): Promise<void> {
  try {
    await store.load({
      view: viewMode.value,
      status: statusFilter.value,
      keyword: keyword.value,
      page: page.value,
      size: LIST_PAGE_SIZE,
    })
  } catch (error) {
    setNotice('error', messageOf(error))
  }
}

function scheduleLoad(delay = 0): void {
  if (loadTimer) {
    clearTimeout(loadTimer)
  }
  loadTimer = setTimeout(() => {
    void loadList()
  }, delay)
}

async function refreshAll(): Promise<void> {
  await Promise.all([loadList(), store.refreshCounts()])
}

void refreshAll()

const activeCount = computed(() => store.counts.active)
const trashedCount = computed(() => store.counts.trash)

const pagedFiles = computed(() => store.files)

const selected = computed(() => store.detail)

const visibleChunks = computed<FileChunk[]>(() => store.chunks)

const confirmMessage = computed(() => {
  const target = confirmTarget.value
  if (!target) {
    return ''
  }
  if (target.action === 'purge') {
    return `确定彻底删除「${target.file.name}」吗？分片与向量会一并移除，无法恢复。`
  }
  return `确定删除「${target.file.name}」吗？删除后进入回收站，保留 ${RETENTION_DAYS} 天。`
})

const chunkEmptyHint = computed(() => {
  const status = selected.value?.status
  if (status === 'pending') {
    return '尚未分片；分片将在下一阶段接入。'
  }
  if (status === 'failed') {
    return '分片失败；重试将在下一阶段接入。'
  }
  if (status === 'chunking') {
    return '正在分片，完成后显示分片结果。'
  }
  if (status === 'embedding') {
    return '正在向量化，完成后显示向量状态。'
  }
  return '尚无分片。'
})

watch([statusFilter, viewMode], () => {
  page.value = 1
  if (viewMode.value === 'trash') {
    selectedId.value = null
    store.clearDetail()
  }
  scheduleLoad()
})

watch(keyword, () => {
  page.value = 1
  scheduleLoad(300)
})

watch(page, () => {
  scheduleLoad()
})

watch(chunkPage, () => {
  if (!selectedId.value) {
    return
  }
  store.loadChunks(selectedId.value, chunkPage.value, CHUNK_PAGE_SIZE)
    .catch((error) => setNotice('error', messageOf(error)))
})

const timeline = computed(() => {
  const file = selected.value
  if (!file) {
    return []
  }
  const steps = [
    { label: '上传完成', state: 'done' },
    { label: '分片', state: 'pending' },
    { label: 'RAG 向量化', state: 'pending' },
  ]
  if (file.status === 'chunked') {
    steps[1] = { label: '分片完成', state: 'done' }
  } else if (file.status === 'chunking') {
    steps[1] = { label: '分片中', state: 'active' }
  } else if (file.status === 'embedding') {
    steps[1] = { label: '分片完成', state: 'done' }
    steps[2] = { label: '向量化中', state: 'active' }
  } else if (file.status === 'ready') {
    steps[1] = { label: '分片完成', state: 'done' }
    steps[2] = { label: '向量化完成', state: 'done' }
  } else if (file.status === 'failed') {
    steps[1] = { label: '分片失败', state: 'failed' }
  }
  return steps
})

function setNotice(tone: NoticeTone, text: string): void {
  notice.value = { tone, text }
  if (noticeTimer) {
    clearTimeout(noticeTimer)
    noticeTimer = undefined
  }
  if (tone !== 'error') {
    noticeTimer = setTimeout(() => {
      if (notice.value?.text === text) {
        notice.value = null
      }
    }, 5_000)
  }
}

async function openDetail(id: string): Promise<void> {
  selectedId.value = id
  chunkPage.value = 1
  resetOcr()
  try {
    await store.loadDetail(id, 1, CHUNK_PAGE_SIZE)
  } catch (error) {
    setNotice('error', messageOf(error))
    closeDetail()
  }
}

function closeDetail(): void {
  selectedId.value = null
  resetOcr()
  store.clearDetail()
}

function stopOcrPoll(): void {
  if (ocrTimer) {
    clearInterval(ocrTimer)
    ocrTimer = undefined
  }
}

function resetOcr(): void {
  stopOcrPoll()
  ocrJob.value = null
  ocrError.value = null
  ocrSubmitting.value = false
  showOcrOverlays.value = true
}

function layoutText(): string {
  const lines: string[] = []
  layoutPages.value.forEach((layoutPage, index) => {
    lines.push(`===== 第 ${index + 1} 页 =====`)
    for (const block of layoutPage.prunedResult?.parsing_res_list ?? []) {
      const content = block.block_content?.trim()
      const label = block.block_label
      if (label === 'table') {
        const rows = blockRows(content)
        if (rows.length > 0) {
          rows.forEach((row) => lines.push(row.join(' | ')))
        } else if (content) {
          lines.push(content)
        }
      } else if (label === 'image' || label === 'figure' || label === 'chart') {
        lines.push(`[${blockLabel(label)}]`)
      } else if (content) {
        lines.push(content)
      }
    }
    lines.push('')
  })
  return lines.join('\n')
}

function downloadOcrText(): void {
  if (!selected.value || layoutPages.value.length === 0) {
    return
  }
  const blob = new Blob([layoutText()], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = `${selected.value.name.replace(/\.pdf$/i, '')}.layout.txt`
  anchor.click()
  URL.revokeObjectURL(url)
}

async function pollOcr(jobId: string): Promise<void> {
  try {
    const job = await fetchOcrJob(jobId)
    if (selectedId.value !== job.fileId) {
      return
    }
    ocrJob.value = job
    if (job.status === 'succeeded' || job.status === 'failed') {
      stopOcrPoll()
    }
  } catch (error) {
    stopOcrPoll()
    ocrError.value = messageOf(error)
  }
}

async function startOcr(): Promise<void> {
  if (!selected.value || ocrSubmitting.value) {
    return
  }
  stopOcrPoll()
  ocrError.value = null
  ocrJob.value = null
  ocrSubmitting.value = true
  try {
    const job = await submitOcr(selected.value.id)
    ocrJob.value = job
    if (job.status !== 'succeeded' && job.status !== 'failed') {
      ocrTimer = setInterval(() => {
        void pollOcr(job.jobId)
      }, 2_000)
    }
  } catch (error) {
    ocrError.value = messageOf(error)
  } finally {
    ocrSubmitting.value = false
  }
}

function askRemove(file: FileItem): void {
  if (store.isProcessing(file)) {
    setNotice('error', `「${file.name}」正在处理，暂时不能删除`)
    return
  }
  if (file.references > 0) {
    setNotice('error', `「${file.name}」被 ${file.references} 个知识库引用，无法删除`)
    return
  }
  confirmTarget.value = { file, action: 'remove' }
}

function askPurge(file: FileItem): void {
  confirmTarget.value = { file, action: 'purge' }
}

async function confirmAction(): Promise<void> {
  const target = confirmTarget.value
  confirmTarget.value = null
  if (!target) {
    return
  }
  const { file, action } = target

  try {
    if (action === 'purge') {
      await store.purge(file)
      if (selectedId.value === file.id) {
        closeDetail()
      }
      setNotice('success', `已彻底删除「${file.name}」`)
    } else {
      await store.remove(file)
      if (selectedId.value === file.id) {
        closeDetail()
      }
      setNotice('success', `已删除「${file.name}」，可在回收站恢复（保留 ${RETENTION_DAYS} 天）`)
    }
    await refreshAll()
  } catch (error) {
    setNotice('error', messageOf(error))
  }
}

async function restoreFile(file: FileItem): Promise<void> {
  try {
    await store.restore(file)
    setNotice('success', `已恢复「${file.name}」`)
    await refreshAll()
  } catch (error) {
    setNotice('error', messageOf(error))
  }
}

function daysLeft(file: FileItem): number {
  if (!file.deletedAt) {
    return 0
  }
  const deleted = new Date(file.deletedAt.replace(' ', 'T')).getTime()
  const elapsed = Date.now() - deleted
  return Math.max(0, RETENTION_DAYS - Math.floor(elapsed / 86_400_000))
}

function handleOpen(file: FileItem): void {
  void openDetail(file.id)
}

async function handleUpload(payload: { files: File[]; rejected: string[] }): Promise<void> {
  uploading.value = true
  try {
    const result = await store.uploadFiles(payload.files)
    uploadOpen.value = false
    viewMode.value = 'active'
    await refreshAll()

    const parts: string[] = []
    if (result.added > 0) {
      parts.push(`新增 ${result.added} 个（未处理）`)
    }
    if (result.reused > 0) {
      parts.push(`${result.reused} 个内容重复已复用`)
    }
    if (payload.rejected.length > 0) {
      parts.push(`${payload.rejected.length} 个被拒绝`)
    }
    if (result.errors.length > 0) {
      setNotice('error', [...parts, ...result.errors].join('；'))
      return
    }
    setNotice(payload.rejected.length > 0 ? 'error' : 'info', parts.join('；') || '没有可上传的文件')
  } catch (error) {
    setNotice('error', messageOf(error))
  } finally {
    uploading.value = false
  }
}

function clearFilters(): void {
  keyword.value = ''
  statusFilter.value = 'all'
}

function dotClass(state: string): string {
  if (state === 'done') {
    return 'bg-emerald-700'
  }
  if (state === 'active') {
    return 'bg-blue-600'
  }
  if (state === 'failed') {
    return 'bg-red-600'
  }
  return 'bg-slate-300'
}

function lineClass(state: string): string {
  if (state === 'done') {
    return 'bg-emerald-200'
  }
  if (state === 'active') {
    return 'bg-blue-200'
  }
  if (state === 'failed') {
    return 'bg-red-200'
  }
  return 'bg-slate-200'
}

function labelClass(state: string): string {
  if (state === 'failed') {
    return 'text-red-700'
  }
  return state === 'pending' ? 'text-slate-500' : 'text-slate-700'
}

function noticeClass(tone: NoticeTone): string {
  if (tone === 'success') {
    return 'border-emerald-200 bg-emerald-50 text-emerald-700'
  }
  if (tone === 'error') {
    return 'border-red-200 bg-red-50 text-red-700'
  }
  return 'border-blue-200 bg-blue-50 text-blue-700'
}

onBeforeUnmount(() => {
  if (noticeTimer) {
    clearTimeout(noticeTimer)
  }
  if (loadTimer) {
    clearTimeout(loadTimer)
  }
  stopOcrPoll()
})
</script>

<template>
  <section>
    <header class="mb-4">
      <h1 class="text-2xl font-semibold tracking-tight">
        文件
      </h1>
      <p class="mt-1 text-sm text-slate-500">
        上传后为「未处理」；分片与 RAG 将在下一阶段接入。列表、回收站与详情已接真实接口。
      </p>
    </header>

    <div
      v-if="notice"
      class="mb-4 flex items-start justify-between gap-3 rounded-lg border p-3 text-sm"
      :class="noticeClass(notice.tone)"
      role="status"
    >
      <span>{{ notice.text }}</span>
      <button
        type="button"
        class="-m-1 flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-current opacity-70 transition-opacity duration-150 hover:opacity-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
        aria-label="关闭提示"
        @click="notice = null"
      >
        <X
          class="h-4 w-4"
          aria-hidden="true"
        />
      </button>
    </div>

    <template v-if="!selected">
      <div class="flex flex-wrap items-center gap-3">
        <div
          class="inline-flex rounded-lg border border-slate-200 bg-white p-0.5"
          role="tablist"
          aria-label="文件视图"
        >
          <button
            type="button"
            role="tab"
            :aria-selected="viewMode === 'active'"
            :class="cn(
              'h-8 rounded-md px-3 text-sm transition-colors duration-150',
              'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2',
              viewMode === 'active' ? 'bg-blue-50 font-medium text-blue-800' : 'text-slate-600 hover:bg-slate-100',
            )"
            @click="viewMode = 'active'"
          >
            文件（{{ activeCount }}）
          </button>
          <button
            type="button"
            role="tab"
            :aria-selected="viewMode === 'trash'"
            :class="cn(
              'h-8 rounded-md px-3 text-sm transition-colors duration-150',
              'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2',
              viewMode === 'trash' ? 'bg-blue-50 font-medium text-blue-800' : 'text-slate-600 hover:bg-slate-100',
            )"
            @click="viewMode = 'trash'"
          >
            回收站（{{ trashedCount }}）
          </button>
        </div>

        <div class="relative">
          <Search
            class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
            aria-hidden="true"
          />
          <input
            v-model="keyword"
            type="search"
            placeholder="搜索文件名或上传人"
            aria-label="搜索文件"
            class="h-9 w-64 rounded-lg border border-slate-500 bg-white pl-9 pr-3 text-sm text-slate-900 placeholder:text-slate-500 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2"
          >
        </div>

        <select
          v-if="viewMode === 'active'"
          v-model="statusFilter"
          aria-label="按状态筛选"
          class="h-9 rounded-lg border border-slate-500 bg-white px-3 text-sm text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2"
        >
          <option value="all">
            全部状态
          </option>
          <option value="pending">
            未处理
          </option>
          <option value="chunking">
            分片中
          </option>
          <option value="chunked">
            已分片
          </option>
          <option value="embedding">
            向量化中
          </option>
          <option value="ready">
            已就绪
          </option>
          <option value="failed">
            失败
          </option>
        </select>

        <div
          v-if="viewMode === 'active'"
          class="ml-auto"
        >
          <Button
            size="sm"
            @click="uploadOpen = true"
          >
            <Plus
              class="h-4 w-4"
              aria-hidden="true"
            />
            上传文件
          </Button>
        </div>
      </div>

      <div class="mt-4 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
        <div class="overflow-x-auto">
          <table class="w-full text-sm">
            <thead class="text-xs font-medium text-slate-600">
              <tr class="border-b border-slate-200 bg-slate-50">
                <th class="h-10 px-4 text-left">
                  名称
                </th>
                <th class="h-10 px-4 text-left">
                  类型
                </th>
                <th class="h-10 px-4 text-right">
                  大小
                </th>
                <th class="h-10 px-4 text-left">
                  上传人
                </th>
                <th class="h-10 px-4 text-left">
                  状态
                </th>
                <th class="h-10 px-4 text-right">
                  分片 / 引用*
                </th>
                <th class="h-10 px-4 text-left">
                  {{ viewMode === 'trash' ? '删除时间' : '上传时间' }}
                </th>
                <th class="h-10 px-4 text-left">
                  最后操作
                </th>
                <th class="h-10 px-4 text-right">
                  操作
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="file in pagedFiles"
                :key="file.id"
                class="h-11 border-b border-slate-200 last:border-0 hover:bg-slate-50"
              >
                <td class="px-4">
                  <button
                    v-if="viewMode === 'active'"
                    type="button"
                    class="block max-w-[240px] truncate text-left font-medium text-slate-900 hover:text-blue-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
                    @click="handleOpen(file)"
                  >
                    {{ file.name }}
                  </button>
                  <span
                    v-else
                    class="block max-w-[240px] truncate font-medium text-slate-700"
                  >{{ file.name }}</span>
                </td>
                <td class="px-4 text-slate-600">
                  .{{ file.type }}
                </td>
                <td class="px-4 text-right tabular-nums text-slate-600">
                  {{ formatSize(file.sizeBytes) }}
                </td>
                <td class="px-4 text-slate-600">
                  {{ file.uploader }}
                </td>
                <td class="px-4">
                  <Badge :tone="STATUS_META[file.status].tone">
                    {{ STATUS_META[file.status].label }}
                  </Badge>
                </td>
                <td class="px-4 text-right tabular-nums text-slate-600">
                  {{ file.chunkCount }} / {{ file.references }}
                </td>
                <td class="px-4 tabular-nums text-slate-500">
                  {{ viewMode === 'trash' ? file.deletedAt : file.createdAt }}
                </td>
                <td class="px-4">
                  <div class="max-w-[110px] truncate text-slate-600">
                    {{ file.lastOperator }}
                  </div>
                  <div
                    class="text-xs tabular-nums"
                    :class="viewMode === 'trash' ? 'text-amber-700' : 'text-slate-500'"
                  >
                    {{ viewMode === 'trash' ? `剩余 ${daysLeft(file)} 天` : file.lastOperatedAt }}
                  </div>
                </td>
                <td class="px-4 text-right">
                  <div
                    v-if="viewMode === 'active'"
                    class="flex items-center justify-end gap-1"
                  >
                    <Button
                      variant="ghost"
                      size="sm"
                      @click="openDetail(file.id)"
                    >
                      查看
                    </Button>

                    <Button
                      variant="ghost"
                      size="sm"
                      class="text-red-700 hover:bg-red-50"
                      :disabled="store.isProcessing(file)"
                      :title="store.isProcessing(file) ? '处理中不可删除' : undefined"
                      @click="askRemove(file)"
                    >
                      删除
                    </Button>
                  </div>

                  <div
                    v-else
                    class="flex items-center justify-end gap-1"
                  >
                    <Button
                      variant="secondary"
                      size="sm"
                      @click="restoreFile(file)"
                    >
                      恢复
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      class="text-red-700 hover:bg-red-50"
                      @click="askPurge(file)"
                    >
                      彻底删除
                    </Button>
                  </div>
                </td>
              </tr>

              <tr v-if="store.files.length === 0">
                <td
                  colspan="9"
                  class="px-4 py-12 text-center"
                >
                  <Layers
                    class="mx-auto h-6 w-6 text-slate-400"
                    aria-hidden="true"
                  />
                  <p class="mt-3 text-base font-semibold text-slate-900">
                    {{ viewMode === 'trash' ? '回收站为空' : '没有匹配的文件' }}
                  </p>
                  <p class="mt-1 text-sm text-slate-500">
                    {{ viewMode === 'trash' ? '删除的文件会在这里保留 30 天。' : '换个关键词或状态试试。' }}
                  </p>
                  <div class="mt-4 flex justify-center">
                    <Button
                      variant="secondary"
                      size="sm"
                      @click="clearFilters()"
                    >
                      清除筛选
                    </Button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <footer class="flex items-center justify-between border-t border-slate-200 px-4 py-2">
          <span class="text-xs text-slate-500">共 {{ store.total }} 个文件，每页 {{ LIST_PAGE_SIZE }} 个</span>
          <Pagination
            v-model:page="page"
            :total="store.total"
            :page-size="LIST_PAGE_SIZE"
          />
        </footer>
      </div>

      <p class="mt-2 text-xs text-slate-500">
        * 引用数在知识库模块接入前恒为 0。
      </p>
    </template>

    <template v-else>
      <button
        type="button"
        class="flex h-8 items-center gap-1 rounded-md px-2 text-sm text-slate-600 transition-colors duration-150 hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
        @click="closeDetail()"
      >
        <ArrowLeft
          class="h-4 w-4"
          aria-hidden="true"
        />
        返回列表
      </button>

      <div class="mt-3 flex flex-wrap items-start justify-between gap-3">
        <div class="min-w-0">
          <div class="flex min-w-0 items-center gap-2">
            <h2 class="truncate text-xl font-semibold">
              {{ selected.name }}
            </h2>
            <Badge :tone="STATUS_META[selected.status].tone">
              {{ STATUS_META[selected.status].label }}
            </Badge>
          </div>
          <p class="mt-1 text-sm text-slate-500">
            .{{ selected.type }} · {{ formatSize(selected.sizeBytes) }} · {{ selected.uploader }} · {{ selected.createdAt }}
          </p>
        </div>

        <div class="flex shrink-0 items-center gap-2">
          <template v-if="selected.status === 'pending'">
            <Button
              size="sm"
              disabled
              title="分片将在下一阶段接入"
            >
              分片
            </Button>
          </template>
          <template v-else-if="selected.status === 'failed'">
            <Button
              size="sm"
              disabled
              title="重试将在下一阶段接入"
            >
              重试
            </Button>
          </template>
          <template v-else-if="selected.status === 'chunked'">
            <Button
              variant="secondary"
              size="sm"
              disabled
              title="分片与 RAG 将在下一阶段接入"
            >
              重新分片
            </Button>
            <Button
              size="sm"
              disabled
              title="RAG 将在下一阶段接入"
            >
              执行 RAG
            </Button>
          </template>
          <template v-else-if="selected.status === 'ready'">
            <Button
              variant="secondary"
              size="sm"
              disabled
              title="分片与 RAG 将在下一阶段接入"
            >
              重新分片
            </Button>
            <Button
              variant="secondary"
              size="sm"
              disabled
              title="RAG 将在下一阶段接入"
            >
              重新 RAG
            </Button>
          </template>
          <span
            v-else
            class="text-xs text-slate-500"
          >处理中…</span>
          <Button
            variant="danger"
            size="sm"
            :disabled="store.isProcessing(selected)"
            :title="store.isProcessing(selected) ? '处理中不可删除' : undefined"
            @click="askRemove(selected)"
          >
            <Trash2
              class="h-4 w-4"
              aria-hidden="true"
            />
            删除
          </Button>
        </div>
      </div>

      <div
        v-if="selected.failureReason"
        class="mt-4 flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700"
        role="alert"
      >
        <CircleAlert
          class="mt-0.5 h-4 w-4 shrink-0"
          aria-hidden="true"
        />
        <span>{{ selected.failureReason }}</span>
      </div>

      <section class="mt-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <h3 class="text-base font-semibold">
          知识库引用（示例）
        </h3>
        <div
          v-if="selected.referencedBy.length > 0"
          class="mt-3 flex flex-wrap gap-2"
        >
          <Badge
            v-for="kb in selected.referencedBy"
            :key="kb"
            tone="info"
          >
            {{ kb }}
          </Badge>
        </div>
        <p
          v-else
          class="mt-3 flex items-center gap-2 text-sm text-slate-500"
        >
          <Link2
            class="h-4 w-4"
            aria-hidden="true"
          />
          尚未被知识库引用。知识库模块接入后在这里展示引用方。
        </p>
      </section>

      <div class="mt-4 grid gap-4 lg:grid-cols-2">
        <section class="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <h3 class="text-base font-semibold">
            文件信息
          </h3>
          <dl class="mt-3 grid grid-cols-3 gap-x-4 gap-y-3 text-sm sm:grid-cols-5">
            <div>
              <dt class="text-xs text-slate-500">
                类型
              </dt>
              <dd class="mt-1 text-slate-700">
                .{{ selected.type }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-slate-500">
                大小
              </dt>
              <dd class="mt-1 tabular-nums text-slate-700">
                {{ formatSize(selected.sizeBytes) }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-slate-500">
                分片数
              </dt>
              <dd class="mt-1 tabular-nums text-slate-700">
                {{ selected.chunkCount }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-slate-500">
                引用数
              </dt>
              <dd class="mt-1 tabular-nums text-slate-700">
                {{ selected.references }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-slate-500">
                上传时间
              </dt>
              <dd class="mt-1 tabular-nums text-slate-700">
                {{ selected.createdAt }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-slate-500">
                最后操作人
              </dt>
              <dd class="mt-1 text-slate-700">
                {{ selected.lastOperator }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-slate-500">
                最后操作时间
              </dt>
              <dd class="mt-1 tabular-nums text-slate-700">
                {{ selected.lastOperatedAt }}
              </dd>
            </div>
          </dl>
        </section>

        <section class="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <h3 class="text-base font-semibold">
            摄取进度
          </h3>
          <ol class="mt-5 flex items-start">
            <li
              v-for="(step, index) in timeline"
              :key="step.label"
              class="relative flex flex-1 flex-col items-center"
              :aria-current="step.state === 'active' ? 'step' : undefined"
            >
              <span
                v-if="index < timeline.length - 1"
                class="absolute left-1/2 top-[5px] h-0.5 w-full"
                :class="lineClass(step.state)"
                aria-hidden="true"
              />
              <span
                class="relative z-10 h-3 w-3 shrink-0 rounded-full ring-4 ring-white"
                :class="dotClass(step.state)"
                aria-hidden="true"
              />
              <span
                class="mt-2 text-center text-xs"
                :class="labelClass(step.state)"
              >
                {{ step.label }}
              </span>
            </li>
          </ol>
        </section>
      </div>

      <section
        v-if="selected.type === 'pdf'"
        class="mt-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-base font-semibold">
            PDF 预览
          </h3>
          <span class="text-xs text-slate-500">支持翻页、页码跳转、缩放</span>
        </div>
        <div class="mt-3">
          <PdfViewer
            :file-id="selected.id"
            :file-name="selected.name"
            :overlays="ocrOverlays"
            :show-overlays="showOcrOverlays"
          />
        </div>
      </section>

      <section
        v-if="selected.type === 'pdf'"
        class="mt-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm"
      >
        <div class="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 class="text-base font-semibold">
              文档解析（PP-StructureV3）
            </h3>
            <p class="mt-1 text-xs text-slate-500">
              识别正文、表格、公式与图片区域；表格输出为 HTML 表格，CPU 上单页约 20–60 秒。
            </p>
          </div>
          <div class="flex shrink-0 items-center gap-2">
            <Button
              v-if="layoutPages.length > 0"
              variant="secondary"
              size="sm"
              @click="downloadOcrText()"
            >
              <Download
                class="h-4 w-4"
                aria-hidden="true"
              />
              下载 TXT
            </Button>
            <Button
              size="sm"
              :loading="ocrSubmitting || ocrRunning"
              :disabled="ocrRunning"
              @click="startOcr()"
            >
              <ScanText
                v-if="!ocrSubmitting && !ocrRunning"
                class="h-4 w-4"
                aria-hidden="true"
              />
              {{ ocrRunning ? '解析中…' : ocrJob ? '重新解析' : '开始解析' }}
            </Button>
          </div>
        </div>

        <p
          v-if="ocrError"
          class="mt-4 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700"
          role="alert"
        >
          {{ ocrError }}
        </p>

        <div
          v-else-if="ocrRunning"
          class="mt-4 rounded-lg border border-amber-200 bg-amber-50 p-4 text-sm text-amber-800"
        >
          <div class="flex items-center gap-2">
            <span class="h-2 w-2 animate-pulse rounded-full bg-amber-500" />
            {{ ocrJob?.status === 'queued' ? '任务排队中…' : '正在解析，请保持页面打开。' }}
          </div>
          <p class="mt-1 text-xs text-amber-700">
            任务总时限 30 分钟；整份 PDF 可能需要数分钟，失败后可以重新提交。
          </p>
        </div>

        <div
          v-else-if="ocrJob?.status === 'failed'"
          class="mt-4 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700"
          role="alert"
        >
          {{ ocrJob.error || '文档解析失败' }}
        </div>

        <div
          v-else-if="ocrJob?.status === 'succeeded'"
          class="mt-4"
        >
          <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500">
            <span>共 {{ ocrPageCount }} 页 · 按区域展示正文 / 表格 / 公式 / 图片</span>
            <div class="flex items-center gap-3">
              <label class="flex items-center gap-1.5 text-slate-600">
                <input
                  v-model="showOcrOverlays"
                  type="checkbox"
                  class="h-3.5 w-3.5 rounded border-slate-300 text-blue-600 focus:ring-blue-500"
                >
                预览中显示区域框（{{ ocrOverlays.length }}）
              </label>
              <Badge tone="success">
                解析完成
              </Badge>
            </div>
          </div>
          <div class="mt-2 max-h-[520px] space-y-3 overflow-y-auto pr-1">
            <section
              v-for="(layoutPage, pageIndex) in layoutPages"
              :key="pageIndex"
              class="rounded-lg border border-slate-200 p-3"
            >
              <div class="flex items-center justify-between text-xs text-slate-500">
                <span>第 {{ pageIndex + 1 }} 页</span>
                <span class="tabular-nums">
                  {{ (layoutPage.prunedResult?.parsing_res_list ?? []).length }} 个区域
                </span>
              </div>
              <div class="mt-2 space-y-2">
                <article
                  v-for="(block, blockIndex) in (layoutPage.prunedResult?.parsing_res_list ?? [])"
                  :key="blockIndex"
                  class="rounded-md border border-slate-100 bg-slate-50/60 p-2"
                >
                  <div class="flex items-center gap-2 text-xs">
                    <Badge
                      :tone="block.block_label === 'table'
                        ? 'warning'
                        : block.block_label === 'formula'
                          ? 'success'
                          : 'neutral'"
                    >
                      {{ blockLabel(block.block_label) }}
                    </Badge>
                    <span class="text-slate-400">{{ block.block_label }}</span>
                  </div>
                  <div
                    v-if="block.block_label === 'table'"
                    class="mt-2 overflow-x-auto"
                  >
                    <table
                      v-if="blockRows(block.block_content).length > 0"
                      class="min-w-full border-collapse text-xs"
                    >
                      <thead>
                        <tr>
                          <th
                            v-for="(cell, cellIndex) in blockRows(block.block_content)[0]"
                            :key="cellIndex"
                            class="border border-slate-300 bg-slate-100 px-2 py-1 text-left font-medium"
                          >
                            {{ cell }}
                          </th>
                        </tr>
                      </thead>
                      <tbody>
                        <tr
                          v-for="(row, rowIndex) in blockRows(block.block_content).slice(1)"
                          :key="rowIndex"
                        >
                          <td
                            v-for="(cell, cellIndex) in row"
                            :key="cellIndex"
                            class="border border-slate-300 px-2 py-1"
                          >
                            {{ cell }}
                          </td>
                        </tr>
                      </tbody>
                    </table>
                    <pre
                      v-else
                      class="whitespace-pre-wrap text-xs text-slate-600"
                    >{{ block.block_content }}</pre>
                  </div>
                  <pre
                    v-else-if="block.block_label === 'formula'"
                    class="mt-2 overflow-x-auto whitespace-pre-wrap rounded bg-white p-2 text-xs text-slate-700"
                  >{{ block.block_content }}</pre>
                  <p
                    v-else-if="['image', 'figure', 'chart'].includes(block.block_label ?? '')"
                    class="mt-2 text-xs text-slate-500"
                  >
                    图片区域（原图见 PDF 预览）
                  </p>
                  <p
                    v-else
                    class="mt-2 whitespace-pre-wrap text-sm leading-6 text-slate-700"
                  >
                    {{ block.block_content || '（空区域）' }}
                  </p>
                </article>
              </div>
            </section>
          </div>
        </div>

        <div
          v-else
          class="mt-4 rounded-lg border border-dashed border-slate-300 bg-slate-50 p-6 text-center text-sm text-slate-500"
        >
          尚未解析。点击「开始解析」提交 PP-StructureV3 文档解析任务。
        </div>
      </section>

      <section class="mt-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <div class="flex items-center justify-between">
          <h3 class="text-base font-semibold">
            分片预览
          </h3>
        </div>

        <div
          v-if="store.chunkTotal === 0"
          class="mt-4 rounded-lg border border-slate-200 bg-slate-50 p-6 text-center text-sm text-slate-500"
        >
          {{ chunkEmptyHint }}
        </div>

        <div
          v-else
          class="mt-4 h-[280px] space-y-2 overflow-y-auto pr-1 sm:h-[360px] lg:h-[420px]"
        >
          <article
            v-for="chunk in visibleChunks"
            :key="chunk.id"
            class="rounded-lg border border-slate-200 p-3"
          >
            <div class="flex items-center justify-between gap-2 text-xs text-slate-500">
              <span class="tabular-nums">#{{ chunk.index }} · {{ chunk.tokens }} tokens</span>
              <Badge :tone="chunk.vectorized ? 'neutral' : 'warning'">
                {{ chunk.vectorized ? '已向量化' : '未向量化' }}
              </Badge>
            </div>
            <p class="mt-2 text-sm leading-6 text-slate-700">
              {{ chunk.text }}
            </p>
          </article>
        </div>

        <div class="mt-4 flex items-center justify-between">
          <span class="text-xs text-slate-500">
            共 {{ store.chunkTotal }} 片，每页 {{ CHUNK_PAGE_SIZE }} 片
          </span>
          <Pagination
            v-if="store.chunkTotal > CHUNK_PAGE_SIZE"
            v-model:page="chunkPage"
            :total="store.chunkTotal"
            :page-size="CHUNK_PAGE_SIZE"
          />
        </div>
      </section>
    </template>

    <FileUploadDrawer
      :open="uploadOpen"
      :uploading="uploading"
      @close="uploadOpen = false"
      @submit="handleUpload"
    />

    <ConfirmDialog
      :open="confirmTarget !== null"
      :title="confirmTarget?.action === 'purge' ? '彻底删除文件' : '删除文件'"
      :message="confirmMessage"
      :confirm-text="confirmTarget?.action === 'purge' ? '彻底删除' : '删除'"
      @confirm="confirmAction()"
      @cancel="confirmTarget = null"
    />
  </section>
</template>
