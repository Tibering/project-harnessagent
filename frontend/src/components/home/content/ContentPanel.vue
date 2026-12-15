<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  ArrowLeft,
  Database,
  RefreshCw,
  Search,
  Trash2,
  X,
} from 'lucide-vue-next'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import ConfirmDialog from '@/components/ui/confirm/ConfirmDialog.vue'
import { submitOcr } from '@/api/ocr'
import {
  deleteParseResult,
  fetchParsePage,
  fetchParseResult,
  fetchParseResults,
  parseArtifactUrl,
  type ParsePageData,
  type ParseResultDetail,
  type ParseResultSummary,
} from '@/api/parse'
import {
  blockCategory,
  blockLabel,
  blockRows,
  sortLayoutBlocks,
  type BlockCategory,
} from '@/lib/layoutBlocks'
import type { LayoutBlock } from '@/api/ocr'

type NoticeTone = 'success' | 'error' | 'info'

const keyword = ref('')
const loading = ref(false)
const results = ref<ParseResultSummary[]>([])
const selected = ref<ParseResultDetail | null>(null)
const pageNo = ref(1)
const pageData = ref<ParsePageData | null>(null)
const pageLoading = ref(false)
const filter = ref<'all' | BlockCategory>('all')
const notice = ref<{ tone: NoticeTone; text: string } | null>(null)
const deleteTarget = ref<ParseResultSummary | null>(null)
const reparsing = ref(false)
const previewUrl = ref<string | null>(null)

let noticeTimer: ReturnType<typeof setTimeout> | undefined

const FILTERS: Array<{ key: 'all' | BlockCategory; label: string }> = [
  { key: 'all', label: '全部' },
  { key: 'text', label: '正文' },
  { key: 'title', label: '标题' },
  { key: 'table', label: '表格' },
  { key: 'formula', label: '公式' },
  { key: 'image', label: '图片' },
]

const pageSummaries = computed(() => selected.value?.manifest.pages ?? [])
const blocks = computed<LayoutBlock[]>(() =>
  sortLayoutBlocks(pageData.value?.prunedResult?.parsing_res_list ?? []),
)
const filteredBlocks = computed(() =>
  filter.value === 'all'
    ? blocks.value
    : blocks.value.filter((block) => blockCategory(block.block_label) === filter.value),
)

function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : '请求失败'
}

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

async function loadResults(): Promise<void> {
  loading.value = true
  try {
    results.value = await fetchParseResults(keyword.value)
  } catch (error) {
    setNotice('error', messageOf(error))
  } finally {
    loading.value = false
  }
}

async function openResult(row: ParseResultSummary): Promise<void> {
  try {
    selected.value = await fetchParseResult(row.id)
    pageNo.value = 1
    filter.value = 'all'
    await loadPage()
  } catch (error) {
    setNotice('error', messageOf(error))
  }
}

function closeResult(): void {
  selected.value = null
  pageData.value = null
  pageNo.value = 1
  filter.value = 'all'
  previewUrl.value = null
}

async function loadPage(): Promise<void> {
  if (!selected.value) {
    return
  }
  pageLoading.value = true
  try {
    pageData.value = await fetchParsePage(selected.value.result.id, pageNo.value)
  } catch (error) {
    setNotice('error', messageOf(error))
  } finally {
    pageLoading.value = false
  }
}

function changePage(): void {
  previewUrl.value = null
  void loadPage()
}

function artifactUrl(block: LayoutBlock): string | null {
  if (!selected.value || !block.cropKey) {
    return null
  }
  return parseArtifactUrl(selected.value.result.id, block.cropKey)
}

function tableRows(block: LayoutBlock): string[][] {
  return blockRows(block.block_content)
}

function isImage(label?: string): boolean {
  return blockCategory(label) === 'image'
}

async function reparse(): Promise<void> {
  if (!selected.value || reparsing.value) {
    return
  }
  reparsing.value = true
  try {
    await submitOcr(selected.value.result.fileId)
    setNotice('info', '已提交重新解析任务，完成后刷新列表查看新结果')
  } catch (error) {
    setNotice('error', messageOf(error))
  } finally {
    reparsing.value = false
  }
}

async function confirmDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target) {
    return
  }
  try {
    await deleteParseResult(target.id)
    deleteTarget.value = null
    if (selected.value?.result.id === target.id) {
      closeResult()
    }
    await loadResults()
    setNotice('success', `已删除「${target.fileName}」的解析结果`)
  } catch (error) {
    setNotice('error', messageOf(error))
  }
}

onMounted(loadResults)

onBeforeUnmount(() => {
  if (noticeTimer) {
    clearTimeout(noticeTimer)
  }
})
</script>

<template>
  <section>
    <header class="mb-4">
      <h1 class="text-2xl font-semibold tracking-tight">
        内容管理
      </h1>
      <p class="mt-1 text-sm text-slate-500">
        查看 PP-StructureV3 的落库结果，按页浏览正文、表格、公式与图片裁剪。
      </p>
    </header>

    <div
      v-if="notice"
      class="mb-4 flex items-start justify-between gap-3 rounded-lg border px-4 py-3 text-sm"
      :class="notice.tone === 'error'
        ? 'border-red-200 bg-red-50 text-red-700'
        : notice.tone === 'success'
          ? 'border-emerald-200 bg-emerald-50 text-emerald-700'
          : 'border-blue-200 bg-blue-50 text-blue-700'"
    >
      <span>{{ notice.text }}</span>
      <button
        type="button"
        class="rounded p-1 hover:bg-white/50"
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
      <div class="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="flex items-center gap-2">
            <div class="relative">
              <Search
                class="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                aria-hidden="true"
              />
              <input
                v-model="keyword"
                type="search"
                placeholder="按文件名搜索"
                class="h-9 w-64 rounded-lg border border-slate-300 bg-white pl-8 pr-3 text-sm text-slate-900 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2"
                @keyup.enter="loadResults"
              >
            </div>
            <Button
              variant="secondary"
              size="sm"
              @click="loadResults"
            >
              搜索
            </Button>
          </div>
          <span class="text-xs text-slate-500">共 {{ results.length }} 条解析结果</span>
        </div>

        <div class="mt-4 overflow-x-auto">
          <table class="min-w-full divide-y divide-slate-200 text-sm">
            <thead>
              <tr class="text-left text-xs text-slate-500">
                <th class="px-3 py-2 font-medium">
                  文件
                </th>
                <th class="px-3 py-2 font-medium">
                  页数
                </th>
                <th class="px-3 py-2 font-medium">
                  block
                </th>
                <th class="px-3 py-2 font-medium">
                  表格
                </th>
                <th class="px-3 py-2 font-medium">
                  公式
                </th>
                <th class="px-3 py-2 font-medium">
                  图片
                </th>
                <th class="px-3 py-2 font-medium">
                  解析器
                </th>
                <th class="px-3 py-2 font-medium">
                  解析时间
                </th>
                <th class="px-3 py-2 text-right font-medium">
                  操作
                </th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 text-slate-700">
              <tr
                v-for="row in results"
                :key="row.id"
                class="hover:bg-slate-50"
              >
                <td class="max-w-[280px] px-3 py-2">
                  <div class="truncate font-medium text-slate-900">
                    {{ row.fileName }}
                  </div>
                  <div class="text-xs text-slate-400">
                    .{{ row.ext }} · 第 {{ row.generation }} 次解析
                  </div>
                </td>
                <td class="px-3 py-2 tabular-nums">
                  {{ row.pageCount }}
                </td>
                <td class="px-3 py-2 tabular-nums">
                  {{ row.blockCount }}
                </td>
                <td class="px-3 py-2 tabular-nums">
                  {{ row.tableCount }}
                </td>
                <td class="px-3 py-2 tabular-nums">
                  {{ row.formulaCount }}
                </td>
                <td class="px-3 py-2 tabular-nums">
                  {{ row.imageCount }}
                </td>
                <td class="px-3 py-2 text-xs text-slate-500">
                  {{ row.parserVersion }}
                </td>
                <td class="px-3 py-2 text-xs tabular-nums text-slate-500">
                  {{ row.createdAt }}
                </td>
                <td class="px-3 py-2 text-right">
                  <div class="flex items-center justify-end gap-2">
                    <Button
                      variant="ghost"
                      size="sm"
                      @click="openResult(row)"
                    >
                      查看
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      class="text-red-700 hover:bg-red-50"
                      @click="deleteTarget = row"
                    >
                      删除
                    </Button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
          <div
            v-if="!loading && results.length === 0"
            class="rounded-lg border border-dashed border-slate-300 bg-slate-50 p-10 text-center text-sm text-slate-500"
          >
            还没有解析结果。到「文件」里解析一份 PDF，成功后会自动出现在这里。
          </div>
          <div
            v-if="loading"
            class="p-6 text-center text-sm text-slate-500"
          >
            加载中…
          </div>
        </div>
      </div>
    </template>

    <template v-else>
      <button
        type="button"
        class="flex h-8 items-center gap-1 rounded-md px-2 text-sm text-slate-600 transition-colors hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
        @click="closeResult"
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
            <Database
              class="h-5 w-5 shrink-0 text-blue-700"
              aria-hidden="true"
            />
            <h2 class="truncate text-xl font-semibold">
              {{ selected.result.fileName }}
            </h2>
            <Badge tone="info">
              第 {{ selected.result.generation }} 次
            </Badge>
          </div>
          <p class="mt-1 text-xs text-slate-500">
            {{ selected.result.parserVersion }} · {{ selected.result.createdAt }} ·
            job {{ selected.result.jobId.slice(0, 8) }}
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-2">
          <Button
            variant="secondary"
            size="sm"
            :loading="reparsing"
            @click="reparse"
          >
            <RefreshCw
              class="h-4 w-4"
              aria-hidden="true"
            />
            重新解析
          </Button>
          <Button
            variant="danger"
            size="sm"
            @click="deleteTarget = selected.result"
          >
            <Trash2
              class="h-4 w-4"
              aria-hidden="true"
            />
            删除
          </Button>
        </div>
      </div>

      <div class="mt-4 grid gap-3 sm:grid-cols-3 lg:grid-cols-6">
        <div class="rounded-lg border border-slate-200 bg-white p-3">
          <div class="text-xs text-slate-500">
            页数
          </div>
          <div class="mt-1 text-lg font-semibold tabular-nums">
            {{ selected.result.pageCount }}
          </div>
        </div>
        <div class="rounded-lg border border-slate-200 bg-white p-3">
          <div class="text-xs text-slate-500">
            block
          </div>
          <div class="mt-1 text-lg font-semibold tabular-nums">
            {{ selected.result.blockCount }}
          </div>
        </div>
        <div class="rounded-lg border border-slate-200 bg-white p-3">
          <div class="text-xs text-slate-500">
            表格
          </div>
          <div class="mt-1 text-lg font-semibold tabular-nums">
            {{ selected.result.tableCount }}
          </div>
        </div>
        <div class="rounded-lg border border-slate-200 bg-white p-3">
          <div class="text-xs text-slate-500">
            公式
          </div>
          <div class="mt-1 text-lg font-semibold tabular-nums">
            {{ selected.result.formulaCount }}
          </div>
        </div>
        <div class="rounded-lg border border-slate-200 bg-white p-3">
          <div class="text-xs text-slate-500">
            图片
          </div>
          <div class="mt-1 text-lg font-semibold tabular-nums">
            {{ selected.result.imageCount }}
          </div>
        </div>
        <div class="rounded-lg border border-slate-200 bg-white p-3">
          <div class="text-xs text-slate-500">
            文件 ID
          </div>
          <div class="mt-1 truncate text-xs tabular-nums text-slate-600">
            {{ selected.result.fileId.slice(0, 8) }}
          </div>
        </div>
      </div>

      <div class="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-3 shadow-sm">
        <label class="flex items-center gap-2 text-sm text-slate-600">
          页码
          <select
            v-model.number="pageNo"
            class="h-8 rounded-md border border-slate-300 bg-white px-2 text-sm text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500"
            @change="changePage"
          >
            <option
              v-for="item in pageSummaries"
              :key="item.pageNo"
              :value="item.pageNo"
            >
              第 {{ item.pageNo }} 页（{{ item.blockCount }} 个区域）
            </option>
          </select>
        </label>
        <div class="flex flex-wrap items-center gap-1">
          <button
            v-for="item in FILTERS"
            :key="item.key"
            type="button"
            class="rounded-md px-2.5 py-1 text-xs font-medium transition-colors"
            :class="filter === item.key
              ? 'bg-blue-600 text-white'
              : 'bg-slate-100 text-slate-600 hover:bg-slate-200'"
            @click="filter = item.key"
          >
            {{ item.label }}
          </button>
          <span class="ml-2 text-xs text-slate-500">显示 {{ filteredBlocks.length }} 个</span>
        </div>
      </div>

      <div class="mt-3 space-y-2">
        <div
          v-if="pageLoading"
          class="rounded-lg border border-slate-200 bg-white p-8 text-center text-sm text-slate-500"
        >
          加载页面…
        </div>
        <div
          v-else-if="filteredBlocks.length === 0"
          class="rounded-lg border border-dashed border-slate-300 bg-slate-50 p-8 text-center text-sm text-slate-500"
        >
          当前页没有该类型的区域。
        </div>
        <template v-else>
          <article
            v-for="(block, index) in filteredBlocks"
            :key="index"
            class="rounded-lg border border-slate-200 bg-white p-3 shadow-sm"
          >
            <div class="flex flex-wrap items-center gap-2 text-xs text-slate-500">
              <Badge
                :tone="block.block_label === 'table'
                  ? 'warning'
                  : block.block_label === 'formula'
                    ? 'success'
                    : isImage(block.block_label)
                      ? 'info'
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
                v-if="tableRows(block).length > 0"
                class="min-w-full border-collapse text-xs"
              >
                <thead>
                  <tr>
                    <th
                      v-for="(cell, cellIndex) in tableRows(block)[0]"
                      :key="cellIndex"
                      class="border border-slate-300 bg-slate-100 px-2 py-1 text-left font-medium"
                    >
                      {{ cell }}
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="(row, rowIndex) in tableRows(block).slice(1)"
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

            <p
              v-else-if="block.block_label === 'formula'"
              class="mt-2 whitespace-pre-wrap rounded bg-slate-50 p-2 font-mono text-xs text-slate-700"
            >
              {{ block.block_content }}
            </p>

            <div
              v-else-if="isImage(block.block_label)"
              class="mt-2 text-xs text-slate-500"
            >
              <img
                v-if="artifactUrl(block)"
                :src="artifactUrl(block)!"
                :alt="blockLabel(block.block_label)"
                class="max-h-64 cursor-zoom-in rounded border border-slate-200 object-contain"
                @click="previewUrl = artifactUrl(block)"
              >
              <span v-else>图片区域（没有裁剪图）</span>
            </div>

            <p
              v-else
              class="mt-2 whitespace-pre-wrap text-sm leading-6 text-slate-700"
            >
              {{ block.block_content || '（空区域）' }}
            </p>

            <div
              v-if="!isImage(block.block_label) && artifactUrl(block)"
              class="mt-2"
            >
              <img
                :src="artifactUrl(block)!"
                alt="区域裁剪图"
                class="max-h-56 cursor-zoom-in rounded border border-slate-200 object-contain"
                @click="previewUrl = artifactUrl(block)"
              >
            </div>
          </article>
        </template>
      </div>
    </template>

    <div
      v-if="previewUrl"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-6"
      role="dialog"
      aria-modal="true"
      @click.self="previewUrl = null"
    >
      <div class="max-h-full max-w-4xl overflow-auto rounded-lg bg-white p-2 shadow-xl">
        <img
          :src="previewUrl"
          alt="裁剪图"
          class="max-h-[80vh] max-w-full object-contain"
        >
      </div>
    </div>

    <ConfirmDialog
      :open="deleteTarget !== null"
      title="删除解析结果"
      :message="`确定删除「${deleteTarget?.fileName ?? ''}」这次解析结果吗？原始文件不会被删除。`"
      confirm-text="删除"
      @confirm="confirmDelete"
      @cancel="deleteTarget = null"
    />
  </section>
</template>
