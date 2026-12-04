<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { CircleAlert, Loader2 } from 'lucide-vue-next'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import { readLimits, type ApiRun, type ProfileLimits } from '@/api/processing'
import { formatSize, type FileItem } from '@/mocks/files'
import { useProcessingStore } from '@/stores/processing'

const props = defineProps<{
  open: boolean
  files: FileItem[]
}>()

const emit = defineEmits<{
  close: []
  finished: [run: ApiRun]
}>()

const store = useProcessingStore()

const selectedCode = ref('')
const selectedRevision = ref<number | null>(null)
const limits = ref<ProfileLimits | null>(null)
const error = ref<string | null>(null)
const panelRef = ref<HTMLElement | null>(null)

let timer: ReturnType<typeof setInterval> | undefined
let notified = false

const pdfFiles = computed(() => props.files.filter((file) => file.type === 'pdf'))
const otherFiles = computed(() => props.files.filter((file) => file.type !== 'pdf'))
const totalBytes = computed(() => pdfFiles.value.reduce((sum, file) => sum + file.sizeBytes, 0))
const selectedProfile = computed(() =>
  store.profiles.find((profile) => profile.code === selectedCode.value) ?? null,
)

const overLimit = computed(
  () => limits.value !== null && totalBytes.value > limits.value.batchBytes,
)

const blockedReason = computed(() => {
  if (otherFiles.value.length > 0) {
    return `本期只处理 PDF：${otherFiles.value.map((file) => file.name).join('、')} 需要移出选择`
  }
  if (pdfFiles.value.length === 0) {
    return '请选择至少一个 PDF'
  }
  if (!selectedCode.value) {
    return '请选择处理方案'
  }
  if (store.loadingVersion) {
    return '正在读取方案版本…'
  }
  if (limits.value === null) {
    return '方案版本缺少 limits.batchBytes / limits.maxAttempts，无法安全处理'
  }
  if (overLimit.value) {
    return `累计 ${formatSize(totalBytes.value)} 超过该版本上限 ${formatSize(limits.value.batchBytes)}`
  }
  return null
})

const running = computed(() => store.run !== null && !store.isFinished())
const canSubmit = computed(
  () => blockedReason.value === null && !store.submitting && store.run === null,
)

function stopPolling(): void {
  if (timer) {
    clearInterval(timer)
    timer = undefined
  }
}

function fail(error_: unknown): void {
  error.value = error_ instanceof Error ? error_.message : '请求失败'
}

async function loadProfiles(): Promise<void> {
  error.value = null
  try {
    await store.loadProfiles()
  } catch (error_) {
    fail(error_)
  }
}

async function onSelectProfile(): Promise<void> {
  error.value = null
  limits.value = null
  const profile = selectedProfile.value
  if (!profile) {
    selectedRevision.value = null
    return
  }
  selectedRevision.value = profile.latestRevision
  try {
    const version = await store.loadVersion(profile.code, profile.latestRevision)
    const parsed = readLimits(version.configuration)
    limits.value = parsed
  } catch (error_) {
    fail(error_)
  }
}

async function submit(): Promise<void> {
  if (!canSubmit.value || !selectedRevision.value) {
    return
  }
  error.value = null
  notified = false
  try {
    const run = await store.submit(
      pdfFiles.value.map((file) => file.id),
      selectedCode.value,
      selectedRevision.value,
    )
    startPolling(run)
  } catch (error_) {
    fail(error_)
  }
}

function startPolling(initial: ApiRun): void {
  stopPolling()
  if (store.isFinished()) {
    notify(initial)
    return
  }
  timer = setInterval(() => {
    void tick()
  }, 1_000)
}

async function tick(): Promise<void> {
  try {
    const run = await store.refresh()
    if (run && store.isFinished()) {
      stopPolling()
      notify(run)
    }
  } catch (error_) {
    stopPolling()
    fail(error_)
  }
}

function notify(run: ApiRun): void {
  if (notified) {
    return
  }
  notified = true
  emit('finished', run)
}

function resetState(): void {
  stopPolling()
  store.reset()
  selectedCode.value = ''
  selectedRevision.value = null
  limits.value = null
  error.value = null
  notified = false
}

function close(): void {
  if (running.value) {
    return
  }
  stopPolling()
  emit('close')
}

function statusTone(status: string): 'info' | 'success' | 'warning' | 'danger' | 'neutral' {
  if (status === 'succeeded') {
    return 'success'
  }
  if (status === 'failed') {
    return 'danger'
  }
  if (status === 'partial') {
    return 'warning'
  }
  if (status === 'running') {
    return 'info'
  }
  return 'neutral'
}

function statusLabel(status: string): string {
  return (
    {
      pending: '排队中',
      running: '处理中',
      succeeded: '成功',
      partial: '部分成功',
      failed: '失败',
    }[status] ?? status
  )
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      resetState()
      void loadProfiles()
    } else {
      stopPolling()
    }
  },
)

watch(selectedCode, () => {
  void onSelectProfile()
})

onBeforeUnmount(stopPolling)
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0 z-40 flex items-center justify-center bg-slate-950/40 p-4"
    @click="close()"
  >
    <div
      ref="panelRef"
      tabindex="-1"
      class="w-full max-w-[560px] rounded-xl border border-slate-200 bg-white p-6 shadow-md focus:outline-none"
      role="dialog"
      aria-modal="true"
      aria-label="解析 PDF"
      @click.stop
    >
      <h2 class="text-xl font-semibold">
        解析 PDF
      </h2>
      <p class="mt-1 text-sm text-slate-500">
        选择处理方案版本，批次内每个文件独立执行；失败不会影响同批其他文件。
      </p>

      <div class="mt-4 rounded-lg border border-slate-200 bg-slate-50 p-3 text-sm text-slate-700">
        <div class="flex items-center justify-between">
          <span>{{ pdfFiles.length }} 个 PDF，累计 {{ formatSize(totalBytes) }}</span>
          <span
            v-if="limits"
            class="text-xs tabular-nums text-slate-500"
          >
            上限 {{ formatSize(limits.batchBytes) }} · 最多重试 {{ limits.maxAttempts }} 次
          </span>
        </div>
        <p
          v-if="otherFiles.length > 0"
          class="mt-1 text-xs text-red-700"
        >
          非 PDF：{{ otherFiles.map((file) => file.name).join('、') }}
        </p>
      </div>

      <label class="mt-4 block text-sm">
        <span class="font-medium text-slate-700">处理方案</span>
        <select
          v-model="selectedCode"
          class="mt-1 h-9 w-full rounded-lg border border-slate-500 bg-white px-3 text-sm text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2"
          :disabled="store.loadingProfiles || store.run !== null"
        >
          <option value="">
            请选择方案（不自动选择）
          </option>
          <option
            v-for="profile in store.profiles"
            :key="profile.code"
            :value="profile.code"
          >
            {{ profile.name }}（{{ profile.code }} · v{{ profile.latestRevision }}）
          </option>
        </select>
      </label>

      <p
        v-if="store.profiles.length === 0 && !store.loadingProfiles && !error"
        class="mt-2 text-xs text-slate-500"
      >
        当前租户还没有处理方案，先通过 POST /processing/profiles 发布一个版本。
      </p>

      <div
        v-if="error"
        class="mt-4 flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700"
        role="alert"
      >
        <CircleAlert
          class="mt-0.5 h-4 w-4 shrink-0"
          aria-hidden="true"
        />
        <span>{{ error }}</span>
      </div>

      <div
        v-if="store.run"
        class="mt-4 rounded-lg border border-slate-200"
      >
        <div class="flex items-center justify-between border-b border-slate-200 px-3 py-2 text-sm">
          <span class="flex items-center gap-2">
            <Badge :tone="statusTone(store.run.status)">
              {{ statusLabel(store.run.status) }}
            </Badge>
            <span class="text-xs text-slate-500">{{ store.run.profileCode }} · v{{ store.run.revision }}</span>
          </span>
          <span
            v-if="running"
            class="flex items-center gap-1 text-xs text-slate-500"
          >
            <Loader2
              class="h-3.5 w-3.5 animate-spin"
              aria-hidden="true"
            />
            轮询中
          </span>
        </div>
        <ul class="divide-y divide-slate-200">
          <li
            v-for="item in store.run.items"
            :key="item.fileId"
            class="px-3 py-2 text-sm"
          >
            <div class="flex items-center justify-between gap-3">
              <span class="min-w-0 truncate text-slate-700">{{ item.fileName ?? item.fileId }}</span>
              <Badge :tone="statusTone(item.status)">
                {{ statusLabel(item.status) }}
              </Badge>
            </div>
            <div class="mt-1 text-xs text-slate-500">
              {{ item.stage ? `阶段：${item.stage}` : '等待开始' }}
              · 尝试 {{ item.attempt }}/{{ item.maxAttempts }}
              <template v-if="item.chunkCount !== null">
                · {{ item.chunkCount }} 个分片
              </template>
            </div>
            <p
              v-if="item.failureReason"
              class="mt-1 text-xs text-red-700"
            >
              {{ item.failureReason }}
            </p>
          </li>
        </ul>
      </div>

      <p
        v-else-if="blockedReason"
        class="mt-3 text-xs text-slate-500"
      >
        {{ blockedReason }}
      </p>

      <div class="mt-6 flex justify-end gap-2">
        <Button
          variant="secondary"
          size="sm"
          :disabled="running"
          @click="close()"
        >
          {{ running ? '处理中…' : store.run ? '关闭' : '取消' }}
        </Button>
        <Button
          v-if="!store.run"
          size="sm"
          :disabled="!canSubmit"
          @click="submit()"
        >
          开始解析
        </Button>
      </div>
    </div>
  </div>
</template>
