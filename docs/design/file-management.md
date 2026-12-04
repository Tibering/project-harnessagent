# 文件管理 · 设计与流程

> 状态：**待签字**。配套：`docs/db/file/spec.md`（决策 D-01 ~ D-32、规则 R-001 ~ R-027）、`docs/db/file/schema.sql`（DDL）。
> 实现状态（2026-11-25）：上传/去重、列表、详情、分片查询、回收站、恢复、彻底删除、到期清理与桶对账已落地；分片与向量化在下一阶段。
> 前端当前是静态原型（`frontend/src/stores/files.ts` + `mocks/files.ts`），后端尚未实现本接口。

## 1. 技术选型

| 位置 | 选型 | 不选谁、为什么 |
|---|---|---|
| 元数据 / 分片 / 向量 | PostgreSQL 17 + pgvector（与现有库同实例） | 不选 Milvus / Qdrant / ES：软删、批次切换、引用计数必须与元数据同事务，拆库就要做一致性补偿；当前量级不需要 |
| 原始字节 | MinIO，私有桶 `harness-files`，key = `{tenant_id}/{yyyyMM}/{sha256}.{ext}` | 不选本地目录：迁移、备份、多副本都要重做；内容寻址让重复 put 天然幂等 |
| 任务执行 | `ThreadPoolTaskExecutor`（core 2 / max 4 / queue 100）+ `ingest_task` 表 | 不选 RabbitMQ / Redis Stream：单实例、量级小；保留「任务表 + 消费者」形态，换 MQ 只换消费者、不改表 |
| 定时任务 | Spring `@Scheduled`：对账 60s、回收站清理每日 03:00、桶对账每日 03:30 | 不引 Quartz / XXL-Job：低频任务不值得一套调度中心 |
| 向量化 | DashScope `text-embedding-v3`，1024 维；10 条/批、串行、60s 超时、3 次重试、断点续跑 | 不选本地模型；框架 `EmbeddingModel` 只有单条接口，批量客户端自建 |
| 解析 / 分片 | agentscope `rag-simple` 的 reader（PDFBox / docx / Tika）+ 自研 chunker | 框架 `TextChunker` 对超长段落按字符硬切，不满足「按标点」；解析交给 reader，但只取纯文本 |
| 上传通道 | 后端中转 multipart，`max-file-size=20MB`、`max-request-size=25MB`，信号量 4 并发，超限 429 | 不选预签名直传：20MB 中转无压力，且能在一处完成 Mime 嗅探 + sha256 + 去重 |

新增依赖：`minio-java`、`agentscope-extensions-rag-simple`（含 Tika / PDFBox，分片/RAG 阶段引入）。`deploy/docker-compose.yml` 需增加 minio 服务与数据卷。

> 注：`10 条/批` 是 DashScope 对 `text-embedding-v3` 的硬限制（官方同步 API 文档，2026-11-25 核对）；
> `60s` 超时、`3 次重试`、`5s` 退避是自定值，压测后调整。解析侧的 reader 已核对 2.0.4 源码：
> 二进制文件用 `ReaderInput.fromPath`，`Document` 已标 `forRemoval`，必须经适配层转纯文本。

### 启动自检与版本字符串

- `DASHSCOPE_API_KEY` 缺失 → 拒绝启动（RAG 阶段生效）；MinIO 连不上 → 拒绝启动；桶不存在 → 自动创建私有桶（D-32）。
- `chunk_spec_version = para500-overlap50-punct-v1`；`parser_version = tika-<ver>/pdfbox-<ver>`。
  两者都由配置生成，和 `file` 上记录的值不一致即视为「需重建」（D-31、R-016），不存布尔标记。

## 2. 关键不变量

- 只有 `ready` 的文件可被知识库引用（R-003）。
- 同一文件同一类型同时只有一条活动任务（R-007，`uq_task_active`）。
- 检索只读 `deleted_at IS NULL AND generation = file.active_chunk_generation`（R-019）。
- 新批次向量化成功才切 active，旧批次同事务软删（R-020）。

## 3. 主流程

### A. 上传与去重

```
前端 POST /files（multipart，单文件）
  → 信号量 tryAcquire(4)，失败返回 429 RATE_LIMITED
  → 体积 ≤ 20MB → 扩展名白名单 txt/md/pdf/docx
  → Tika 嗅探 MIME + 扩展名双重校验（R-015），不符 40002
  → 流式落临时文件，同时计算 sha256
  → 查 (tenant_id, content_hash, deleted_at IS NULL)
      ├─ 命中且状态正常：删临时文件，200 { file, deduplicated: true }
      ├─ 命中且 failed：同事务重置 pending、清 failure_reason、软删未激活批次的 chunk
      │   （保留 active 批次，历史任务不动）→ 200 { file, deduplicated: true }
      └─ 未命中：put MinIO → INSERT file(status='pending') → 200 { file, deduplicated: false }
  → INSERT 撞 23505（并发同 hash）：key 是内容寻址的，与已存记录共享同一对象，不删对象，按命中返回（R-017）
  → DB 写入失败：删对象，返回 50000
```

- 前端逐个 POST，一个失败不影响其余；同名不覆盖（D-14）。
- 上传成功停在 `pending`，不自动触发分片（D-26）。
- 命中 failed 记录时用户的本意是“让它能跑”，所以复用并重置，而不是让他先删旧记录（D-29）。

### B. 分片 → 向量化 → 就绪

```
POST /files/{id}/chunk
  → 状态校验：chunking / embedding 中 → 已有活动任务，返回 200 { status, taskId }（幂等，不新建）
  → 其他非法状态 → 409 CONFLICT
  → 事务：INSERT ingest_task(type='chunk', generation=历史最大值+1, attempt=0)
          → file.status='chunking'
  → 线程池消费任务：
      1. 从 MinIO 取对象，按扩展名选 reader 抽文本
      2. 段落优先切分，500 字 / 重叠 50 / 超长按标点
      3. 同一事务写入整批：批量 INSERT file_chunk(generation=目标批次, embedding=NULL)
         → file.status='chunked'、chunk_spec_version / parser_version = 当前值
  → 失败：attempt < 3 → 5s 后同一任务行重试
           attempt = 3 → task.status='failed'、file.status='failed'、failure_reason
     （批次写入是原子的，失败不会留下半批分片，重试可复用同一 generation）

POST /files/{id}/embed
  → 已有活动任务：200 { status, taskId }，不新建（幂等）
  → 仅 chunked / ready 可调；目标批次 = 任务上记录的 generation
     （重算向量时取当前 active 批次，不新建批次）
  → 按 10 条一批调用 DashScope，串行，跳过 embedding IS NOT NULL（R-023）
  → 全部成功：事务内 file.active_chunk_generation = 目标批次
             → file.status='ready'、旧批次 deleted_at = now()
  → 任一批 3 次失败：整文件 failed；已写入的向量保留，重试继续续跑
```

- 重建期间文件状态离开 `ready`：新的知识库引用被阻止，已有引用继续读旧批次（D-05 只管新增引用）。
- `POST /files/{id}/retry` 仅 `failed` 可用：新建任务行、attempt 从 0 起、`file.status` 回到对应阶段。
- `ready` 文件再点「分片」= 重新分片（新批次）；点「向量化」= 只重算当前批次向量，文本不动。
- 对账（R-024）：启动 + 每 60s，`running` 超 10 分钟置 failed，`pending` 超 5 分钟重新投递，并按任务结果回填 `file.status`。

### C. 删除 → 回收站 → 恢复 / 到期清理

```
DELETE /files/{id}
  → chunking / embedding 中 → 409 CONFLICT
  → reference_count > 0 → 409 FILE_REFERENCED(40903)（本期恒为 0，路径先写全）
  → file.deleted_at = now()；chunk 不级联（检索已按文件过滤）

POST /files/{id}/restore
  → 同租户存在同 hash 的有效文件 → 409 FILE_CONFLICT_ON_RESTORE(40904)
  → 否则 deleted_at = NULL；唯一索引 23505 兜底

每日 03:00 清理
  → 扫 deleted_at < now() - 30d，批 100
  → 每条：事务内 DELETE file_chunk → DELETE ingest_task → DELETE file
  → 提交后删 MinIO 对象；同 key 仍被其他记录引用时跳过（软删后重新上传会共享对象）；失败只记日志，下一轮继续（R-021）
  → 每日 03:30 桶对账：≥24h 且 storage_key 不在库中的对象视为孤儿并删除
```

- DB 先删、对象后删是刻意的：本期不提供下载/预览，短暂的「库有记录、对象缺失」不会进入任何用户可见路径。

## 4. 接口与错误码

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/files` | multipart 单文件，返回 `{ file, deduplicated }` |
| GET | `/files` | `view=active\|trash`、`status`、`keyword`、`page`、`size` |
| GET | `/files/{id}` | 详情，不含 chunks |
| GET | `/files/{id}/chunks` | 分片分页，默认 20 |
| GET | `/files/{id}/markdown` | 合并最新未删除分片批次，返回 Markdown 下载内容；不保存副本 |
| POST | `/files/{id}/chunk` | 首次分片 / 重新分片 |
| POST | `/files/{id}/embed` | 首次向量化 / 重算当前批次 |
| POST | `/files/{id}/retry` | 仅 failed |
| DELETE | `/files/{id}` | 软删 |
| POST | `/files/{id}/restore` | 恢复 |
| POST | `/files/{id}/purge` | 不可逆删除 |

| 错误码 | HTTP | 场景 |
|---|---|---|
| `FILE_TYPE_UNSUPPORTED(40002)` | 400 | 扩展名或 MIME 不在白名单 |
| `FILE_TOO_LARGE(40003)` | 400 | 超过 20MB |
| `FILE_REFERENCED(40903)` | 409 | 被知识库引用，拒删（本期不触发） |
| `FILE_CONFLICT_ON_RESTORE(40904)` | 409 | 恢复时同 hash 有效文件已存在 |

成功统一 HTTP 200 + `code:0`；去重命中不是错误。

## 5. 前端联动

- 列表每页 5 条，后端 `size` 由前端传；回收站忽略 `status` 筛选。
- 详情抽屉在 `chunking` / `embedding` 时每 2s 轮询 `GET /files/{id}`，状态离开处理中即停（分片阶段实现）。
- 列表仅在当前页存在处理中文件时每 3s 刷新（分片阶段实现）。
- `referenceCount` 本期恒 0；「知识库引用（示例）」在前端保留 mock，接入后改为接口字段。
