# 文件管理域 · 规格（待签字）

> 状态：**待签字**，语义与规则需责任人签字；DDL 见同目录 `schema.sql`，与
> `backend/src/main/resources/db/migration/V20261125192341__file_init.sql` 一致，已在本地库执行。
> 关联：`docs/agentscope-java.md`（reader/chunker/embedding 复用）、`docs/design/file-management.md`（中间件选型与主流程）；知识库模块尚未建。

## 1. 范围

- 上传、去重、解析、分片、向量化、删除（软删）与引用检查。
- 不做：批量多选上传（支持单文件与文件夹拖拽，逐个入库）、版本链、按知识库重切、文件更新/覆盖、审计表、租户配额、下载/预览原文、病毒扫描与 OCR。
- 知识库只引用**文件**；`kb_file` 桥接表**等知识库原型确定后再建**，本轮 DDL 不含它。

## 2. 已定决策

| 编号 | 决策 |
|---|---|
| D-01 | 文件库独立于知识库，知识库 M:N 引用文件 |
| D-02 | 分片归文件；全局一套分片参数，所有库共享同一份 chunk |
| D-03 | 全局一个 embedding 模型：DashScope `text-embedding-v3`，1024 维 |
| D-04 | 改分片参数 → 文件标记「需重建」，人工触发，旧 chunk 在重建成功前保留 |
| D-05 | 只有「已就绪（ready）」的文件可被知识库引用 |
| D-06 | 向量化由文件模块触发（列表/详情手动执行） |
| D-07 | 删除为软删；被引用时拒删（409）；chunk 不级联，检索按文件与 active 批次过滤；移除引用不动 chunk |
| D-08 | 摄取任务：单机线程池 2–4 并发，失败最多重试 3 次 |
| D-09 | 上传：单文件 + 文件夹（逐个入库）；白名单 txt/md/pdf/docx，单文件 ≤ 20MB |
| D-10 | 同租户按 `content_hash` 去重，重复上传返回已有记录；同名允许 |
| D-11 | 分片默认：段落优先，目标 500 字、重叠 50 字，超长按标点切 |
| D-12 | chunk 接口分页，默认 20 条/页 |
| D-13 | 记录「最后操作人 / 最后操作时间」，在上传、分片、RAG、重试时更新 |
| D-14 | 不支持文件更新：同名新内容作为新文件入库，界面提示删除旧文件并更新引用 |
| D-15 | 软删保留 30 天可恢复；恢复时同租户已有同 hash 的有效文件则拒绝；到期物理删除文件、chunk、向量与存储对象 |
| D-16 | 体验期同租户成员均可操作并记录最后操作人；正式认证落地后再按「上传者或管理员」收紧 |
| D-17 | `file` 记录 `chunk_spec_version`、`parser_version`：上传时写入当前配置值，分片成功时覆盖；与当前配置不一致即视为「需重建」，不存布尔标记 |
| D-18 | 上传安全：服务端 MIME 嗅探 + 扩展名白名单双重校验；解析在受限线程池并设超时 |
| D-19 | 本期不做独立审计表与租户配额，作为认证 / 多租户阶段的后续项 |
| D-20 | 向量表自管 `file_chunk`；只复用 agentscope 的 reader，embedding 走自建 DashScope 批量客户端（框架 `EmbeddingModel` 只支持单条）；不引入 `PgVectorStore` 的表 |
| D-21 | 重建分片引入批次 `generation`：新批次取该文件历史最大值 + 1（无历史为 1）；新批次向量化成功后才切换 `file.active_chunk_generation`，旧批次同事务软删 |
| D-22 | 原始字节存 MinIO 私有桶，key 为 `{tenant_id}/{yyyyMM}/{sha256}.{ext}`；不做预签名直传与原文下载 |
| D-23 | 任务执行用单实例进程内线程池 + `ingest_task` 表，不引入 MQ；重启由启动对账兜底 |
| D-24 | 进度回传用轮询：详情 2s，列表 3s 且仅当前页存在处理中文件时（分片/向量化阶段实现） |
| D-25 | 上传走服务端中转 multipart，同租户 4 并发，超限 429；去重命中返回 200 + `deduplicated: true` |
| D-26 | 上传成功后停在 `pending`，分片与向量化都由人工触发 |
| D-27 | 解析复用 agentscope reader（PDFBox / docx / Tika）；分片自研，固定 500 字 / 50 重叠 / 段落优先 / 超长按标点（框架 `TextChunker` 的超长段落是按字符硬切，不满足） |
| D-28 | `ingest_task` 记录目标批次 `generation`，重试与对账按批次定位 |
| D-29 | 去重命中 `failed` 文件时：重置为 `pending`、清空 `failure_reason`、软删未激活批次的 chunk（保留 active），历史任务不删 |
| D-30 | 重复触发幂等：同一文件已有同类型活动任务时，`chunk` / `embed` 返回 200 + 当前状态 + `taskId`，不新建任务、不报 409 |
| D-31 | 版本字符串由配置生成：`chunk_spec_version = para500-overlap50-punct-v1`，`parser_version = tika-<ver>/pdfbox-<ver>`；改任一值即触发重建 |
| D-32 | 启动自检：`DASHSCOPE_API_KEY` 缺失拒启（RAG 阶段生效）；MinIO 连不上拒启，桶不存在则自动创建私有桶 |

## 3. 状态机

```
pending ──chunk──▶ chunking ──ok──▶ chunked ──embed──▶ embedding ──ok──▶ ready
   ▲                    │                                │
   │                    └──── fail ──▶ failed ◀──────────┘
   └────────── 重新分片 / 人工重试 ──────────┘
```

- `chunking` / `embedding` 为任务执行中；同一文件同一时刻只允许一个活动任务。
- `failed` 可由人工「重试」回到失败的那一步（新任务行，attempt 从 0 起）。
- 去重命中 `failed` 文件时，由上传路径直接重置为 `pending`（D-29），不经过人工重试。
- `file.status` 是给列表用的派生快照，与任务状态同事务更新；对账时以 `ingest_task` 为准回填。

## 4. 实体与关系

| 表 | 说明 |
|---|---|
| `file` | 文件元数据、内容 hash、存储 key、状态、当前可检索批次、embedding 模型/维度 |
| `file_chunk` | 分片文本与向量（`vector(1024)`），按 `generation` 分批，属于文件 |
| `ingest_task` | 分片/向量化任务，目标批次、状态、重试次数、错误 |

关系：`file 1—* file_chunk`；`file 1—* ingest_task`。
知识库引用（`kb_file`）等知识库原型确定后再建，届时补 `file *—* knowledge_base`。

派生字段（不落库）：`chunk_count`（最新批次的有效分片数，列表用于展示分片进度）、`reference_count` 由聚合查询得出。

## 5. 规则与落点

| 编号 | 规则 | 落点 |
|---|---|---|
| R-001 | 所有读写强制 `tenant_id` 过滤 | 应用 + 索引（应用层唯一入口） |
| R-002 | 同租户未删除文件 `content_hash` 唯一 | `uq_file_tenant_hash` 部分唯一索引 |
| R-003 | 只有 `ready` 可被引用 | 应用校验；DB 无法跨表表达 |
| R-004 | 被引用文件不可删除 | 应用校验；依赖 `kb_file`，知识库模块接入后生效 |
| R-005 | 状态机流转合法 | 领域方法；DB CHECK 仅约束枚举 |
| R-006 | 重新分片写新批次，旧批次暂不软删；新批次的分片与状态更新在同一事务，失败不残留 | `generation` + 部分唯一索引 + 应用层事务 |
| R-007 | 同一文件同类任务只允许一个活动任务 | `uq_task_active` 部分唯一索引 |
| R-008 | 上传类型与大小白名单 | 应用 + `file.ext` CHECK |
| R-009 | 向量模型/维度全局一致 | 配置 + `file.embedding_*` 记录 |
| R-010 | 任务最多重试 3 次 | `max_attempts` + 任务执行器 |
| R-011 | 分片参数全局，变更需标记重建 | 配置 + 运维流程 |
| R-012 | 每次状态变更更新最后操作人与时间 | 应用层写入（与状态同事务） |
| R-013 | 恢复软删文件时若同 hash 有效文件已存在则拒绝 | 应用层检查；唯一索引兜底（23505） |
| R-014 | 软删满 30 天物理清除文件、chunk、向量与存储对象 | 定时任务；`idx_file_purge` |
| R-015 | 上传类型需扩展名与 MIME 双重校验 | 应用层（Tika detect + 白名单） |
| R-016 | 版本字段与当前配置不一致即「需重建」 | 应用层比对 `chunk_spec_version` / `parser_version` |
| R-017 | 并发上传同 hash 时捕获唯一冲突并返回已有记录 | 应用层捕获 23505，按幂等处理 |
| R-018 | 启动/定时对账：超时的 running 任务置 failed，`file.status` 按任务结果回填 | 定时任务 + 管理入口 |
| R-019 | 检索只读 `deleted_at IS NULL AND generation = file.active_chunk_generation` | 查询条件 + `idx_chunk_file` |
| R-020 | 新批次向量化成功才切 active，旧批次同事务软删 | 应用层事务 |
| R-021 | 物理删除顺序：DB 事务先删，MinIO 对象后删；同 key 仍被其他记录引用时不删；失败由每日桶对账兜底 | 定时任务 + 对账 |
| R-022 | 上传并发用信号量限 4，超限直接 429（`RATE_LIMITED`） | 应用层 |
| R-023 | 向量化断点续跑：跳过 `embedding IS NOT NULL` 的分片 | 任务执行器 |
| R-024 | 对账：`running` 超 10 分钟置 failed，`pending` 超 5 分钟重新投递；以任务表为准回填 `file.status` | 启动 + 每 60s 定时任务 |
| R-025 | 去重命中 failed 文件时重置状态并清理未激活批次，避免半成品 chunk 残留 | 应用层事务 |
| R-026 | 活动任务存在时重复触发按幂等处理，返回当前状态与 taskId | 应用层捕获 23505 + 查询活动任务 |
| R-027 | 启动自检 API key 与 MinIO 连通性，失败拒启；桶缺失自动创建 | 启动 runner |

## 6. 访问路径（TOP）

1. 列表：`tenant_id + deleted_at IS NULL` 按 `created_at DESC` 分页，聚合最新批次的 chunk 数与引用数。
2. 详情：按 `file_id` 取文件；分片按 `deleted_at IS NULL` + `chunk_index` 分页（默认 20）。
3. 检索（知识库模块接入后）：`kb_file(kb_id) → file_chunk`，过滤 `deleted_at IS NULL AND generation = active`，`embedding <=> query` 取 top-k（cosine）。
4. 任务轮询：`status IN ('pending')` 按 `created_at` 取任务。
5. 回收站：`deleted_at IS NOT NULL` 按 `deleted_at DESC` 分页；清理扫 `deleted_at < now() - 30d`。

## 7. 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/files` | multipart 单文件，返回 `{ file, deduplicated }` |
| GET | `/files` | `view=active\|trash`、`status`、`keyword`、`page`、`size`（前端传 5） |
| GET | `/files/{id}` | 详情，不含 chunks |
| GET | `/files/{id}/chunks` | 分片分页，默认 20 |
| POST | `/files/{id}/chunk` | 首次分片 / 重新分片（新批次） |
| POST | `/files/{id}/embed` | 首次向量化 / 重算当前批次向量 |
| POST | `/files/{id}/retry` | 仅 `failed` 可调，新建任务行 |
| DELETE | `/files/{id}` | 软删 |
| POST | `/files/{id}/restore` | 恢复 |
| POST | `/files/{id}/purge` | 不可逆删除（仅回收站中的文件） |

新增错误码：`FILE_TYPE_UNSUPPORTED(40002)`、`FILE_TOO_LARGE(40003)`、`FILE_REFERENCED(40903)`、`FILE_CONFLICT_ON_RESTORE(40904)`。去重命中不是错误，返回 200 + `code:0`；已有活动任务时 `chunk` / `embed` 幂等返回 200 + `{ status, taskId }`（D-30）。

> 实现状态：上传、列表、详情、分片查询、软删、恢复、彻底删除已实现；`chunk` / `embed` / `retry` 属于下一阶段。

## 8. 待确认 / 风险

- `kb_file` 与 `knowledge_base` 均推迟到知识库模块；届时补 `kb_id` 物理外键，并启用 R-004 的删除拦截。本期 `reference_count` 恒为 0。
- 体验期没有角色模型，同租户成员可执行全部操作（D-16）；认证落地后需补「上传者或管理员」校验。
- 审计表、租户配额为显式后续项（D-19），上线前必须补齐或书面接受风险。
- MIME 嗅探依赖 Tika detect，与 RAG reader 的 Tika 依赖同源，引入时统一版本。
- `uploader_id` 指向体验期内存用户，暂无外键；正式认证落地后再评估。
- agentscope 的 `Document` / `Knowledge` 自 2.0.0 起标 `forRemoval`：解析必须经 `TextExtractor` 适配层，对外只暴露纯文本；`ReaderInput` 对二进制文件要用 `fromPath`，不是 `fromFile`。
- HNSW 索引参数（`m`、`ef_construction`）需按量级压测后调整；本期先建默认参数索引。
- **HNSW 是索引后过滤**：`generation = active` 不参与索引扫描，候选集混有旧批次，可能凑不满 top-k。体验期（chunk < 10 万）可接受；上量后改用 `hnsw.iterative_scan = relaxed_order`，或按 active 集合重建索引。取舍见 `docs/adr/0005-hnsw-post-filter.md`。
- 20MB 上限与 500 字分片参数需要按真实文档回归一次。
- 分片/向量化的失败重试是否需要退避策略：本期固定 5s，后续按失败分布再调。
- MinIO 桶对账（孤儿对象）与回收站清理都在 `@Scheduled` 单实例执行，多副本部署前必须换分布式锁或独立 worker。

## 9. 签字

| 角色 | 姓名 | 日期 |
|---|---|---|
| 业务/产品 | 待指定 | |
| 技术负责人 | 待指定 | |
