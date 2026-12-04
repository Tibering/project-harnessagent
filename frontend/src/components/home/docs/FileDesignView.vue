<script setup lang="ts">
import Badge from '@/components/ui/badge/Badge.vue'

interface MiddlewareRow {
  slot: string
  choice: string
  reason: string
}

interface Flow {
  key: string
  title: string
  summary: string
  steps: string[]
}

interface ApiRow {
  method: string
  path: string
  note: string
}

interface ErrorRow {
  code: string
  http: string
  scene: string
}

const middleware: MiddlewareRow[] = [
  {
    slot: '元数据 / 分片 / 向量',
    choice: 'PG17 + pgvector（同实例）',
    reason: '软删、批次切换、引用计数必须与元数据同事务；拆库要补一致性，当前量级也不需要。',
  },
  {
    slot: '原始字节',
    choice: 'MinIO 私有桶 `harness-files`',
    reason: 'key 为 `{tenant_id}/{yyyyMM}/{sha256}.{ext}`，内容寻址让重复 put 幂等；本地目录要被卷迁移和多副本拖住。',
  },
  {
    slot: '任务执行',
    choice: '进程内线程池（2–4）+ `ingest_task` 表',
    reason: '单实例、量级小；保留「任务表 + 消费者」形态，将来换 MQ 只换消费者，不改表。',
  },
  {
    slot: '定时任务',
    choice: 'Spring `@Scheduled`',
    reason: '对账 60s、回收站清理每日 03:00、桶对账 03:30；低频任务不引 Quartz / XXL-Job。',
  },
  {
    slot: '向量化',
    choice: 'DashScope `text-embedding-v3`（1024 维）',
    reason: '10 条/批（官方硬限制）、串行、60s 超时、3 次重试、断点续跑；框架 EmbeddingModel 只有单条接口，批量客户端自建。',
  },
  {
    slot: '解析 / 分片',
    choice: 'agentscope reader + 自研 chunker',
    reason: 'PDFBox / docx / Tika 的边界交给 reader；框架 chunker 对超长段落按字符硬切，所以 500/50/段落优先/按标点自己实现。',
  },
  {
    slot: '上传通道',
    choice: '后端中转 multipart，信号量 4 并发',
    reason: '20MB 中转无压力，还能在一处完成 MIME 嗅探 + sha256 + 去重；超限直接 429。',
  },
]

const invariants: string[] = [
  '只有 `ready` 的文件可被知识库引用。',
  '同一文件同一类型同时只有一条活动任务（`uq_task_active`）。',
  '检索只读 `deleted_at IS NULL AND generation = file.active_chunk_generation`。',
  '新批次向量化成功才切 active，旧批次同事务软删。',
]

const configs: string[] = [
  '`DASHSCOPE_API_KEY` 缺失拒启（RAG 阶段生效）；MinIO 连不上拒启；桶不存在自动创建私有桶。',
  '`chunk_spec_version = para500-overlap50-punct-v1`、`parser_version = tika-<ver>/pdfbox-<ver>`，与记录不一致即视为需重建。',
]

const flows: Flow[] = [
  {
    key: 'upload',
    title: 'A. 上传与去重',
    summary: '前端逐个 POST，一个失败不影响其余；同名不覆盖，成功停在 `pending`。',
    steps: [
      '信号量 `tryAcquire(4)`，失败返回 429 `RATE_LIMITED`。',
      '校验体积 ≤ 20MB 与扩展名白名单 txt / md / pdf / docx。',
      'Tika 嗅探 MIME + 扩展名双重校验，不符返回 40002。',
      '流式落临时文件，同时计算 sha256。',
      '查 `(tenant_id, content_hash, deleted_at IS NULL)`：命中且状态正常则删临时文件，返回 `{ file, deduplicated: true }`。',
      '命中且 `failed`：同事务重置 `pending`、清失败原因、软删未激活批次 chunk（保留 active），再返回 `deduplicated: true`。',
      '未命中则 put MinIO → INSERT `file(status=\'pending\')` → 返回 `deduplicated: false`。',
      'INSERT 撞 23505（并发同 hash）：key 与已存记录共享同一对象，不删，按命中返回。',
      'DB 写入失败：删对象，返回 50000。',
    ],
  },
  {
    key: 'ingest',
    title: 'B. 分片 → 向量化 → 就绪',
    summary: '新批次写完后才切换 active，旧批次在切换前保持可检索；重建期间文件离开 ready，新引用被阻止。',
    steps: [
      '`POST /files/{id}/chunk`：已有同类型活动任务时返回 200 + 当前状态与 taskId（幂等）；非法状态才 409。',
      '事务内 INSERT `ingest_task(type=\'chunk\', generation=历史最大值+1)`，并把文件置为 `chunking`。',
      '线程池取任务：从 MinIO 读对象，按扩展名选 reader 抽文本。',
      '段落优先切分：500 字 / 重叠 50 / 超长按标点。',
      '同一事务写入整批 `file_chunk`（目标批次，`embedding` 为 NULL），文件置为 `chunked` 并记录 `chunk_spec_version` / `parser_version`；失败不留半批。',
      '失败重试：attempt < 3 时 5s 后同一任务行重试；到 3 次置 `failed` 并写 `failure_reason`。',
      '`POST /files/{id}/embed`：已有活动任务时幂等返回；目标批次取任务上记录的 generation，按 10 条一批调用 DashScope，跳过已向量化的分片做续跑。',
      '全部成功后同事务切 `active_chunk_generation`、置 `ready`、旧批次软删。',
    ],
  },
  {
    key: 'delete',
    title: 'C. 删除 → 回收站 → 恢复 / 到期清理',
    summary: 'DB 先删、对象后删；孤儿对象由每日桶对账兜底。',
    steps: [
      '`DELETE /files/{id}`：处理中返回 409；引用数 > 0 返回 40903（本期恒为 0）。',
      '软删只写 `deleted_at`，chunk 不级联，检索已按文件过滤。',
      '`POST /files/{id}/restore`：同租户已有同 hash 有效文件返回 40904，否则清空 `deleted_at`。',
      '每日 03:00 扫 `deleted_at < now() - 30d`，批 100：先删 chunk、任务，再删 file。',
      '事务提交后删 MinIO 对象，失败只记日志，下一轮继续。',
      '每日 03:30 桶对账：≥ 24h 且 `storage_key` 不在库中的对象按孤儿删除。',
    ],
  },
]

const apis: ApiRow[] = [
  { method: 'POST', path: '/files', note: 'multipart 单文件，返回 { file, deduplicated }' },
  { method: 'GET', path: '/files', note: 'view / status / keyword / page / size' },
  { method: 'GET', path: '/files/{id}', note: '详情，不含 chunks' },
  { method: 'GET', path: '/files/{id}/chunks', note: '分片分页，默认 20' },
  { method: 'POST', path: '/files/{id}/chunk', note: '首次分片 / 重新分片' },
  { method: 'POST', path: '/files/{id}/embed', note: '首次向量化 / 重算当前批次' },
  { method: 'POST', path: '/files/{id}/retry', note: '仅 failed' },
  { method: 'DELETE', path: '/files/{id}', note: '软删' },
  { method: 'POST', path: '/files/{id}/restore', note: '恢复' },
  { method: 'POST', path: '/files/{id}/purge', note: '不可逆删除' },
]

const errorCodes: ErrorRow[] = [
  { code: 'FILE_TYPE_UNSUPPORTED(40002)', http: '400', scene: '扩展名或 MIME 不在白名单' },
  { code: 'FILE_TOO_LARGE(40003)', http: '400', scene: '超过 20MB' },
  { code: 'FILE_REFERENCED(40903)', http: '409', scene: '被知识库引用，拒删（本期不触发）' },
  { code: 'FILE_CONFLICT_ON_RESTORE(40904)', http: '409', scene: '恢复时同 hash 有效文件已存在' },
]

function segments(text: string): string[] {
  return text.split('`')
}
</script>

<template>
  <div>
    <div class="flex flex-wrap items-start justify-between gap-3">
      <div class="min-w-0">
        <h3 class="text-lg font-semibold">
          设计稿
        </h3>
        <p class="mt-1 text-xs text-slate-500">
          来源：docs/design/file-management.md · 配套 docs/db/file/spec.md
        </p>
      </div>
      <Badge tone="warning">
        待签字
      </Badge>
    </div>

    <h4 class="mt-5 text-sm font-semibold">
      技术选型
    </h4>
    <div class="mt-2 overflow-hidden rounded-lg border border-slate-200">
      <table class="w-full text-sm">
        <thead class="bg-slate-50 text-xs font-medium text-slate-600">
          <tr class="border-b border-slate-200">
            <th class="h-9 px-3 text-left font-medium">
              位置
            </th>
            <th class="h-9 px-3 text-left font-medium">
              选型
            </th>
            <th class="h-9 px-3 text-left font-medium">
              不选谁、为什么
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="row in middleware"
            :key="row.slot"
            class="border-b border-slate-200 last:border-0 align-top"
          >
            <td class="px-3 py-2 text-slate-900">
              {{ row.slot }}
            </td>
            <td class="px-3 py-2 text-slate-700">
              <template
                v-for="(part, index) in segments(row.choice)"
                :key="index"
              >
                <code
                  v-if="index % 2 === 1"
                  class="rounded bg-slate-100 px-1 font-mono text-xs"
                >{{ part }}</code>
                <template v-else>
                  {{ part }}
                </template>
              </template>
            </td>
            <td class="px-3 py-2 text-slate-600">
              <template
                v-for="(part, index) in segments(row.reason)"
                :key="index"
              >
                <code
                  v-if="index % 2 === 1"
                  class="rounded bg-slate-100 px-1 font-mono text-xs"
                >{{ part }}</code>
                <template v-else>
                  {{ part }}
                </template>
              </template>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <h4 class="mt-6 text-sm font-semibold">
      关键不变量
    </h4>
    <ul class="mt-2 space-y-1">
      <li
        v-for="rule in invariants"
        :key="rule"
        class="flex gap-2 text-sm leading-6 text-slate-700"
      >
        <span
          class="mt-2 h-1 w-1 shrink-0 rounded-full bg-slate-400"
          aria-hidden="true"
        />
        <span>
          <template
            v-for="(part, index) in segments(rule)"
            :key="index"
          >
            <code
              v-if="index % 2 === 1"
              class="rounded bg-slate-100 px-1 font-mono text-xs"
            >{{ part }}</code>
            <template v-else>
              {{ part }}
            </template>
          </template>
        </span>
      </li>
    </ul>

    <h4 class="mt-6 text-sm font-semibold">
      启动自检与版本
    </h4>
    <ul class="mt-2 space-y-1">
      <li
        v-for="item in configs"
        :key="item"
        class="flex gap-2 text-sm leading-6 text-slate-700"
      >
        <span
          class="mt-2 h-1 w-1 shrink-0 rounded-full bg-slate-400"
          aria-hidden="true"
        />
        <span>
          <template
            v-for="(part, index) in segments(item)"
            :key="index"
          >
            <code
              v-if="index % 2 === 1"
              class="rounded bg-slate-100 px-1 font-mono text-xs"
            >{{ part }}</code>
            <template v-else>
              {{ part }}
            </template>
          </template>
        </span>
      </li>
    </ul>

    <h4 class="mt-6 text-sm font-semibold">
      主流程
    </h4>
    <div class="mt-2 space-y-3">
      <section
        v-for="flow in flows"
        :key="flow.key"
        class="rounded-lg border border-slate-200 p-4"
      >
        <h5 class="text-sm font-semibold text-slate-900">
          {{ flow.title }}
        </h5>
        <p class="mt-1 text-xs text-slate-500">
          {{ flow.summary }}
        </p>
        <ol class="mt-3 list-decimal space-y-1 pl-5 text-sm leading-6 text-slate-700">
          <li
            v-for="(step, index) in flow.steps"
            :key="index"
          >
            <template
              v-for="(part, partIndex) in segments(step)"
              :key="partIndex"
            >
              <code
                v-if="partIndex % 2 === 1"
                class="rounded bg-slate-100 px-1 font-mono text-xs"
              >{{ part }}</code>
              <template v-else>
                {{ part }}
              </template>
            </template>
          </li>
        </ol>
      </section>
    </div>

    <h4 class="mt-6 text-sm font-semibold">
      接口
    </h4>
    <div class="mt-2 overflow-hidden rounded-lg border border-slate-200">
      <table class="w-full text-sm">
        <thead class="bg-slate-50 text-xs font-medium text-slate-600">
          <tr class="border-b border-slate-200">
            <th class="h-9 w-16 px-3 text-left font-medium">
              方法
            </th>
            <th class="h-9 px-3 text-left font-medium">
              路径
            </th>
            <th class="h-9 px-3 text-left font-medium">
              说明
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="api in apis"
            :key="`${api.method} ${api.path}`"
            class="border-b border-slate-200 last:border-0"
          >
            <td class="px-3 py-2">
              <span class="rounded-md bg-slate-100 px-1.5 py-0.5 font-mono text-xs text-slate-600">
                {{ api.method }}
              </span>
            </td>
            <td class="px-3 py-2 font-mono text-xs text-slate-700">
              {{ api.path }}
            </td>
            <td class="px-3 py-2 text-slate-600">
              {{ api.note }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <h4 class="mt-6 text-sm font-semibold">
      错误码
    </h4>
    <div class="mt-2 overflow-hidden rounded-lg border border-slate-200">
      <table class="w-full text-sm">
        <thead class="bg-slate-50 text-xs font-medium text-slate-600">
          <tr class="border-b border-slate-200">
            <th class="h-9 px-3 text-left font-medium">
              错误码
            </th>
            <th class="h-9 w-16 px-3 text-left font-medium">
              HTTP
            </th>
            <th class="h-9 px-3 text-left font-medium">
              场景
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="row in errorCodes"
            :key="row.code"
            class="border-b border-slate-200 last:border-0"
          >
            <td class="px-3 py-2 font-mono text-xs text-slate-700">
              {{ row.code }}
            </td>
            <td class="px-3 py-2 text-slate-600">
              {{ row.http }}
            </td>
            <td class="px-3 py-2 text-slate-600">
              {{ row.scene }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <p class="mt-4 text-xs leading-5 text-slate-500">
      成功统一 HTTP 200 + <code class="rounded bg-slate-100 px-1 font-mono text-xs">code:0</code>；去重命中不是错误。
    </p>
  </div>
</template>
