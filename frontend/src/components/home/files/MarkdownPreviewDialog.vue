<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowDownToLine, CircleAlert, Loader2, X } from 'lucide-vue-next'
import Button from '@/components/ui/button/Button.vue'
import { fetchMarkdown, type MarkdownDocument } from '@/api/files'
import { downloadMarkdownFile, renderMarkdown } from '@/lib/markdown'

const props = defineProps<{
  open: boolean
  file: { id: string; name: string } | null
}>()

const emit = defineEmits<{ close: [] }>()

const markdown = ref<MarkdownDocument | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)
const dialogRef = ref<HTMLElement | null>(null)
const rendered = computed(() => markdown.value ? renderMarkdown(markdown.value.content) : '')

let requestVersion = 0
let lastFocused: HTMLElement | null = null

async function load(): Promise<void> {
  const fileId = props.file?.id
  const version = ++requestVersion
  markdown.value = null
  error.value = null
  if (!props.open || !fileId) {
    loading.value = false
    return
  }

  loading.value = true
  try {
    const result = await fetchMarkdown(fileId)
    if (version === requestVersion) {
      markdown.value = result
    }
  } catch (reason) {
    if (version === requestVersion) {
      error.value = reason instanceof Error ? reason.message : 'Markdown 加载失败'
    }
  } finally {
    if (version === requestVersion) {
      loading.value = false
    }
  }
}

function close(): void {
  emit('close')
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    close()
  }
}

function download(): void {
  if (!markdown.value) {
    return
  }
  downloadMarkdownFile(markdown.value.content, markdown.value.filename)
}

watch(
  () => [props.open, props.file?.id] as const,
  async ([open]) => {
    if (open) {
      lastFocused = document.activeElement as HTMLElement | null
      window.addEventListener('keydown', onKeydown)
      await load()
      dialogRef.value?.querySelector<HTMLElement>('button')?.focus()
    } else {
      requestVersion++
      window.removeEventListener('keydown', onKeydown)
      lastFocused?.focus()
      lastFocused = null
      markdown.value = null
      error.value = null
      loading.value = false
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  requestVersion++
  window.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/40 p-4"
    @click.self="close()"
  >
    <section
      ref="dialogRef"
      class="flex max-h-[88vh] w-full max-w-[960px] flex-col overflow-hidden rounded-xl border border-slate-200 bg-white shadow-md"
      role="dialog"
      aria-modal="true"
      aria-labelledby="markdown-preview-title"
    >
      <header class="flex shrink-0 items-center justify-between gap-3 border-b border-slate-200 px-6 py-4">
        <div class="min-w-0">
          <h2
            id="markdown-preview-title"
            class="text-xl font-semibold text-slate-900"
          >
            Markdown 预览
          </h2>
          <p class="mt-1 truncate text-sm text-slate-500">
            {{ markdown?.filename ?? file?.name }}
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-2">
          <Button
            variant="secondary"
            size="sm"
            :disabled="!markdown || loading"
            @click="download()"
          >
            <ArrowDownToLine
              class="h-4 w-4"
              aria-hidden="true"
            />
            下载 .md
          </Button>
          <button
            type="button"
            class="flex h-8 w-8 items-center justify-center rounded-lg text-slate-500 transition-colors duration-150 hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
            aria-label="关闭 Markdown 预览"
            @click="close()"
          >
            <X
              class="h-4 w-4"
              aria-hidden="true"
            />
          </button>
        </div>
      </header>

      <div
        v-if="loading"
        class="flex min-h-48 items-center justify-center gap-2 text-sm text-slate-500"
        role="status"
      >
        <Loader2
          class="h-4 w-4 animate-spin"
          aria-hidden="true"
        />
        正在合成 Markdown…
      </div>

      <div
        v-else-if="error"
        class="m-6 flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-700"
        role="alert"
      >
        <CircleAlert
          class="mt-0.5 h-4 w-4 shrink-0"
          aria-hidden="true"
        />
        <span>{{ error }}</span>
      </div>

      <main
        v-else-if="markdown"
        class="min-h-0 flex-1 overflow-y-auto px-6 py-5"
      >
        <!-- eslint-disable vue/no-v-html -- rendered HTML is sanitized by DOMPurify in renderMarkdown. -->
        <article
          class="markdown-preview mx-auto max-w-[720px] text-sm leading-6 text-slate-700"
          v-html="rendered"
        />
        <!-- eslint-enable vue/no-v-html -->
      </main>
    </section>
  </div>
</template>

<style scoped>
@reference "../../../styles/index.css";

.markdown-preview :deep(h1) {
  @apply mb-4 mt-2 text-2xl font-semibold tracking-tight text-slate-900;
}

.markdown-preview :deep(h2) {
  @apply mb-3 mt-8 text-xl font-semibold text-slate-900;
}

.markdown-preview :deep(h3) {
  @apply mb-2 mt-6 text-base font-semibold text-slate-900;
}

.markdown-preview :deep(p) {
  @apply mb-4 leading-6;
}

.markdown-preview :deep(ul) {
  @apply mb-4 list-disc space-y-1 pl-6;
}

.markdown-preview :deep(ol) {
  @apply mb-4 list-decimal space-y-1 pl-6;
}

.markdown-preview :deep(blockquote) {
  @apply mb-4 border-l-2 border-slate-300 pl-4 text-slate-600;
}

.markdown-preview :deep(a) {
  @apply text-blue-800 underline underline-offset-2;
}

.markdown-preview :deep(pre) {
  @apply mb-4 overflow-x-auto rounded-lg bg-slate-50 p-4 font-mono text-xs leading-5 text-slate-800;
}

.markdown-preview :deep(code:not(pre code)) {
  @apply rounded bg-slate-100 px-1 py-0.5 font-mono text-xs text-slate-800;
}

.markdown-preview :deep(table) {
  @apply mb-4 w-full border-collapse text-left text-sm;
}

.markdown-preview :deep(th) {
  @apply border-b border-slate-300 bg-slate-50 px-3 py-2 font-medium text-slate-700;
}

.markdown-preview :deep(td) {
  @apply border-b border-slate-200 px-3 py-2 align-top;
}
</style>
