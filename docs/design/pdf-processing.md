# PDF 处理流程 · 设计与接口

> 状态：实现态（2026-12-04）。配套：`docs/superpowers/plans/2026-12-04-pdf-processing-pipeline.md`、示例模板 `deploy/processing/pdf-generic-template.json`。
> 范围：仅处理文件管理中的 PDF；txt/md/docx 与向量化不在本期。

## 1. 为什么是配置驱动

PDF 版式差异大，任何「代码里写好 500 字、30 字符阈值」的做法都会把通用流程变成只服务某一类文件。这里把**所有影响处理结果的参数**放进流程版本：

- 状态图：每个阶段 id、后继、是否终态；
- 步骤：阶段 → 处理器 id → 参数；
- 区域规则：9 种区域类型各自的 keep/drop 与前缀；
- 分片：长度、重叠、断句标点、段落分隔；
- 限额：批次字节上限、重试次数、OCR 端点与模型。

代码只提供处理器实现，不提供任何默认参数。缺项、拼错、步骤与状态图不一致都会被拒绝。

## 2. 数据模型

| 表 | 说明 |
|---|---|
| `processing_profile` | 租户内唯一的方案（`tenant_id, code`） |
| `processing_profile_version` | 方案版本：`configuration` 存完整 JSON，`checksum` 为 sha256，发布后不可改 |
| `processing_run` | 一次批量运行，绑定一个版本；`total_bytes` 受版本 `limits.batchBytes` 约束 |
| `processing_run_item` | 运行内每个文件的状态、阶段、尝试次数、generation、失败原因 |
| `processing_ocr_cache` | OCR 中间结果，键为 `(file_id, page_no, content_hash, render_key)` |

分片结果仍写 `file_chunk`（`generation = 历史最大值 + 1`），与 `docs/db/rag/spec.md` 的 D-02 一致：`file_chunk` 是过渡期预览数据，检索域迁移到 `rag_*` 后再切换。

## 3. 处理链

```
POST /processing/runs
  → 校验方案版本、租户、PDF 类型、未删除、累计体积 ≤ limits.batchBytes
  → 事务写 processing_run + 每个文件一条 processing_run_item（pending）
  → 线程池逐条消费（harness.processing.worker-count）
      1. 从 MinIO 取对象到临时文件
      2. PDFBox 抽每页文本行坐标 → 按最大横向空白切栏 → 竖向间距聚区域
      3. 区域分类：页眉/页脚（小字号单行且在带内）、标题、表格（列间隙）、公式（符号比例）、正文
      4. 文本不足页（< minTextCharsPerPage）渲染 PNG → 查 OCR 缓存 → 命中复用，否则调 Ollama
      5. 按 页 → 区域号 排序，套用区域规则（drop/前缀），同页相邻同类型用 regionSeparator 合并
      6. 逐区域调用分片器（不跨区域），整批写 file_chunk，更新 file.status=chunked
  → 失败：attempt < maxAttempts 时重试，否则 failed；单文件失败不阻塞同批
  → 运行汇总：succeeded / partial / failed
```

区域编号 `p0001-r0001` 只用于本次处理的排序与排错，不写入分片正文，也不落库。

## 4. 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/processing/profiles` | `{code,name,configuration}` 新建方案并发布 revision 1 |
| GET | `/processing/profiles` | 当前租户方案与最新 revision |
| POST | `/processing/profiles/{code}/versions` | 发布新 revision（旧版本只读） |
| GET | `/processing/profiles/{code}/versions/{revision}` | 取版本 JSON 与 checksum |
| POST | `/processing/runs` | `{profileCode,revision,fileIds[]}` 创建批次 |
| GET | `/processing/runs/{id}` | 运行状态与逐文件结果 |

错误：配置缺项/非法 `VALIDATION_FAILED(40001)`；非 PDF `FILE_TYPE_UNSUPPORTED(40002)`；超过批次上限 `FILE_TOO_LARGE(40003)`；方案/版本/运行/文件不存在 `NOT_FOUND(40401)`；方案重复 `CONFLICT(40901)`。

## 5. 使用步骤

1. 取 `deploy/processing/pdf-generic-template.json`，按需改参数；
2. `POST /processing/profiles`（`configuration` 传整个 JSON 字符串）；
3. 上传 PDF 到文件管理；
4. `POST /processing/runs`，`fileIds` 填上传返回的 id；
5. 轮询 `GET /processing/runs/{id}`，完成后用 `GET /files/{id}/chunks` 查看分片。

> 模板只是示例内容，不参与任何自动选择：必须显式创建方案并按 revision 触发。

## 6. 配置字段（全部必填）

- `stages.initial` + `stages.nodes[]`：id/next/terminal；首个步骤必须从 initial 开始，且每一步都沿图前进。
- `steps[]`：`stage`、`handler` ∈ {`page-state`,`pdfbox-layout`,`ollama-ocr`,`reading-order`,`paragraph-chunker`}、`params`（见下）。
- `pdfbox-layout`：`lineToleranceRatio`、`horizontalOverlapRatio`、`lineGapFactor`、`columnGapRatio`、`columnMinLines`、`headerBandRatio`、`footerBandRatio`、`headingScale`、`headingMaxLines`、`tableColumnGapRatio`、`tableMinRows`、`formulaSymbolRatio`。
- `page-state`：`minTextCharsPerPage`。
- `ollama-ocr`：`endpoint`、`model`、`prompt`、`dpi`、`timeoutSeconds`、`temperature`、`maxTokens`。
- `reading-order`：`regionSeparator`（允许换行）。
- `regions`：`heading/body/table/formula/image/caption/header/footer/unknown` 每种都要有 `action` 与 `prefix`。
- `chunk`：`maxChars`、`overlapChars`（< maxChars）、`sentencePunctuation`、`paragraphSeparator`。
- `limits`：`batchBytes`、`maxAttempts`。

## 7. 复现与恢复

- 每个运行固定 `profile_version_id`；改配置只能发新 revision。
- OCR 缓存键包含文件内容 hash 与「端点+模型+提示词+DPI+温度+maxTokens」，相同输入重跑不再请求模型。
- 分片结果确定性：相同 PDF、相同版本、相同缓存必然得到相同分片。
- 启动与每 60s 扫描 `pending`、超时 `running`，按重试上限重新投递或置失败；新批次写入在事务内完成，失败不留半批分片。

## 8. 已知限制

- 旋转页面、极端多栏（>2 层嵌套）按当前启发式可能分栏不准；参数可调但不能保证所有版式。
- 表格只做区域级保留与列间隙识别，不做单元格重建。
- 扫描页 OCR 质量取决于所配模型；模型版本变化不属于「同版本可复现」。
- 并发与吞吐未压测；`worker-count`/`queue-capacity` 是显式配置，不做自动扩缩。

## 9. 前端与集成测试

前端在文件列表中勾选一份或多份文件，点击「解析选中」，或在 PDF 详情点击「解析 PDF / 重试解析」：

1. 在弹窗中明确选择租户方案；前端默认不选择方案，也不会填补配置缺项。
2. 选择后读取方案最新 revision 并展示 revision、批次字节上限和重试次数；批次中混入非 PDF、无方案、缺少限额或超限时禁止提交。
3. 点击「开始解析」后轮询运行状态；运行中禁止关闭弹窗，避免失去当前批次进度；结束后刷新文件列表与分片详情。

后端 + MinIO + PostgreSQL 运行后，在仓库根目录执行：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/pdf-e2e.ps1 `
  -PdfPath "E:\path\to\document.pdf"
```

脚本从 `deploy/processing/pdf-generic-template.json` 创建或发布新版本，上传给定 PDF，提交处理并轮询，最后打印分片预览。文字版 PDF 不需要 Ollama；扫描版 PDF 还需要 Ollama 已加载 Xiaomi OCR 模型。
