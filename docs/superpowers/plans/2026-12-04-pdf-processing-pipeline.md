# 通用 PDF 解析与分片 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在文件管理域内，用可配置的流程对已上传 PDF 做版面分区、区域分类、按类处理、阅读序聚合与可配置分片；扫描页通过小米 OCR（本机 Ollama）补齐文字。

**Architecture:** 流程配置按「方案 → 不可变版本」落库，版本内容是一份完整 JSON（状态图、步骤、区域规则、分片参数、限额）。运行时把版本解析成 `WorkflowConfig`，按步骤调用 Java 注册表中的处理器；处理器之间通过 `PipelineContext` 传递页面、文本行、区域与 OCR 结果。批次内每个 PDF 独立一条运行项，单文件失败不影响其他文件。

**Tech Stack:** Java 21 / Spring Boot 3.5 / MyBatis-Plus / Flyway / PostgreSQL 17 + pgvector / MinIO / Apache PDFBox 3 / JDK HttpClient（Ollama）。

**Spec:** 本仓库对话中确认的设计（见 `docs/design/pdf-processing.md`，本计划同步补充）。相关草案：`docs/db/rag/spec.md`（检索域，未签字）、`docs/db/file/spec.md`（文件域，旧固定参数待改）。

## Global Constraints

- 仅处理 `file.ext = 'pdf'`；txt/md/docx 本期不进入该流程。
- 不得以代码内置值补齐 PDF 处理参数；必需配置缺失即拒绝创建运行，错误信息指明缺失项。
- 批次累计体积上限来自所选配置版本（当前约定 100MB），单文件仍受 `harness.file.max-bytes` 约束。
- 每个运行固定 `profile_version_id`；已发布版本不可修改，修改必须产生新 revision。
- 处理器只能从 Java 注册表选择，不执行用户代码。
- 同一文件同一 `run` 只允许一条运行项；重新处理产生新的运行与 generation。
- 分片写入沿用 `file_chunk` + `generation`（与 `docs/db/rag/spec.md` D-02 一致：`file_chunk` 作为过渡期预览数据，检索域后续迁到 `rag_*`）。
- 已执行的 Flyway 迁移不得修改，只新增。
- 测试生成的 PDF 由测试代码构造，不依赖仓库内某一份具体 PDF。

## Review Focus

- 纯图片 PDF：`PDFTextStripper` 无输出，必须走 OCR，且 OCR 失败要落成可读失败原因而不是空分片。
- 双栏 / 页眉页脚：阅读序错误会让分片语义错乱；页眉页脚默认丢弃但必须可配置保留。
- 配置 JSON 缺字段或拼错字段名：必须 400 拒绝，不能静默使用缺省值。
- 重跑同一运行：OCR 结果来自缓存，分片序号与内容一致；不得出现半批 `file_chunk`。
- 批次内单文件损坏：其余文件仍完成，运行汇总为 `partial`。

---

### Task 1: 流程配置与运行记录的数据库结构

**Files:**
- Create: `backend/src/main/resources/db/migration/V20261204100000__processing_profile.sql`
- Create: `backend/src/main/java/com/project/harnessagent/entity/processing/ProcessingProfileEntity.java`
- Create: `backend/src/main/java/com/project/harnessagent/entity/processing/ProcessingProfileVersionEntity.java`
- Create: `backend/src/main/java/com/project/harnessagent/entity/processing/ProcessingRunEntity.java`
- Create: `backend/src/main/java/com/project/harnessagent/entity/processing/ProcessingRunItemEntity.java`
- Create: `backend/src/main/java/com/project/harnessagent/entity/processing/ProcessingOcrCacheEntity.java`
- Create: `backend/src/main/java/com/project/harnessagent/mapper/processing/*Mapper.java`
- Test: `backend/src/test/java/com/project/harnessagent/processing/ProcessingSchemaTests.java`

**Interfaces:**
- Produces: 表 `processing_profile`、`processing_profile_version`、`processing_run`、`processing_run_item`、`processing_ocr_cache`；实体与 BaseMapper。

- [ ] **Step 1: 写迁移**：五张表 + 唯一索引（方案按租户+code 唯一、版本按方案+revision 唯一、运行项按 run+file 唯一、OCR 缓存按 file+page+content_hash+render_key 唯一）。
- [ ] **Step 2: 实体与 Mapper**：字段与列一一对应，JSON 配置以 `String` 存 `jsonb` 列（`@TableName` + `@TableId(type = IdType.INPUT)`，与现有实体风格一致）。
- [ ] **Step 3: 测试**：Testcontainers 启动后断言五张表存在、唯一索引生效（重复插入抛 `DuplicateKeyException`）。
- [ ] **Step 4: 提交** `feat: 新增 PDF 处理流程配置与运行记录表`。

### Task 2: 流程配置模型、校验与版本管理

**Files:**
- Create: `backend/src/main/java/com/project/harnessagent/processing/config/WorkflowConfig.java`（含 `Stage`、`Step`、`RegionRule`、`ChunkSpec`、`Limits` 嵌套 record）
- Create: `backend/src/main/java/com/project/harnessagent/processing/config/WorkflowConfigParser.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/config/WorkflowConfigValidator.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/handler/HandlerRegistry.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/ProfileService.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/ProcessingController.java`
- Create: `backend/src/main/java/com/project/harnessagent/dto/processing/*.java`
- Test: `backend/src/test/java/com/project/harnessagent/processing/WorkflowConfigTests.java`

**Interfaces:**
- Produces: `WorkflowConfigParser.parse(String) -> WorkflowConfig`（未知字段/缺字段抛 `BizException(VALIDATION_FAILED)`）；`ProfileService.create(code,name,json)`、`ProfileService.publish(code,json)`、`ProfileService.list()`、`ProfileService.version(code,revision)`；REST `GET/POST /processing/profiles`、`POST /processing/profiles/{code}/versions`。

- [ ] **Step 1: 失败测试**：缺 `chunk.maxChars`、未知步骤处理器、状态图引用不存在节点、区域规则缺 `header` 四类用例都必须抛 40001。
- [ ] **Step 2: 实现解析+校验**：Jackson 严格模式（`FAIL_ON_UNKNOWN_PROPERTIES`），数值必须 > 0，`steps` 非空且顺序覆盖 `stages.initial → 终态`，每个 handler 的必需参数齐全。
- [ ] **Step 3: 版本管理**：发布时 revision 自增、写 checksum（JSON 的 sha256），旧版本只读。
- [ ] **Step 4: 测试 + 提交** `feat: 支持 PDF 流程方案与不可变版本`。

### Task 3: PDF 版面提取与区域分类

**Files:**
- Modify: `backend/pom.xml`（新增 `org.apache.pdfbox:pdfbox:3.0.3`）
- Create: `backend/src/main/java/com/project/harnessagent/processing/pdf/PdfTextLayout.java`（页面/行/区域模型）
- Create: `backend/src/main/java/com/project/harnessagent/processing/pdf/PdfLayoutReader.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/pdf/RegionClassifier.java`
- Test: `backend/src/test/java/com/project/harnessagent/processing/PdfLayoutReaderTests.java`
- Test helper: `backend/src/test/java/com/project/harnessagent/support/PdfFixtures.java`

**Interfaces:**
- Produces: `PdfLayoutReader.read(Path pdf, LayoutParams params) -> PdfLayout`；`PdfLayout.page(int).lines()`；`RegionClassifier.classify(page, lines, params) -> List<Region>`，`Region.id()` 形如 `p0001-r0002`，按页、栏、y 排序。
- Consumes: Task 2 的 `WorkflowConfig.limits/layout` 参数。

- [ ] **Step 1: 生成测试 PDF**：测试代码用 PDFBox 动态生成单栏、双栏、带页眉页脚、纯图片页四种 PDF。
- [ ] **Step 2: 失败测试**：断言单栏行数、阅读序、双栏先左后右、页眉在 `headerBandRatio` 内被标 `header`、无文本页 `lines` 为空。
- [ ] **Step 3: 实现 `PdfLayoutReader`**：`PDFTextStripper` 子类收集 `TextPosition`，按 y 容差聚行，按最大 x 间隙切栏。
- [ ] **Step 4: 实现 `RegionClassifier`**：竖直间距聚类成区域，按字体比例/带状位置/列间隙/公式符号比例分类。
- [ ] **Step 5: 测试 + 提交** `feat: PDF 版面行与区域识别`。

### Task 4: 处理器链、OCR 客户端与聚合分片

**Files:**
- Create: `backend/src/main/java/com/project/harnessagent/processing/PipelineContext.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/handler/PageStateHandler.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/handler/LayoutHandler.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/handler/OcrHandler.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/handler/AggregateHandler.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/handler/ChunkHandler.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/ocr/OcrClient.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/ocr/OllamaOcrClient.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/chunk/Chunker.java`
- Test: `backend/src/test/java/com/project/harnessagent/processing/ChunkerTests.java`
- Test: `backend/src/test/java/com/project/harnessagent/processing/PipelineTests.java`

**Interfaces:**
- Produces: `Chunker.chunk(String text, ChunkSpec spec) -> List<String>`（段落优先、按配置标点断句、重叠按字符回退到标点边界，结果确定）；`OcrClient.recognize(byte[] png, OcrParams params) -> String`；`PipelineContext.chunks() -> List<String>`。
- Consumes: Task 3 的 `PdfLayout`、`Region`。

- [ ] **Step 1: 分片失败测试**：短文本不切；超长段按标点切；重叠字符数等于配置；同输入两次结果逐字节相同；区域之间不产生跨区 chunk。
- [ ] **Step 2: 实现 `Chunker`**。
- [ ] **Step 3: OCR 失败测试**：用替身 `OcrClient` 返回固定文本，断言纯图片页进入 OCR 分支、文本充足页不调用；OCR 异常时区域保留为空并抛可读错误。
- [ ] **Step 4: 实现五个处理器**：`page-state` 标 OCR 页；`layout` 建区域；`ocr` 渲染 PNG → 客户端 → 按 markdown 结构建区域；`aggregate` 按阅读序过滤/拼接；`chunk` 逐区域切分并顺号。
- [ ] **Step 5: 测试 + 提交** `feat: PDF 处理器链与可配置分片`。

### Task 5: 批次运行、幂等、重试与恢复

**Files:**
- Modify: `backend/src/main/java/com/project/harnessagent/storage/FileStorage.java`、`MinioFileStorage.java`、`backend/src/test/java/com/project/harnessagent/support/InMemoryFileStorage.java`（新增 `get(String key, Path target)`）
- Create: `backend/src/main/java/com/project/harnessagent/processing/RunService.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/RunExecutor.java`
- Create: `backend/src/main/java/com/project/harnessagent/processing/ProcessingJobs.java`
- Create: `backend/src/main/java/com/project/harnessagent/config/ProcessingConfig.java`（线程池，大小来自 `harness.processing.worker-count`）
- Modify: `backend/src/main/java/com/project/harnessagent/mapper/file/FileChunkMapper.java`（`maxGeneration`、批量插入）
- Test: `backend/src/test/java/com/project/harnessagent/processing/RunServiceTests.java`

**Interfaces:**
- Produces: `RunService.create(List<UUID> fileIds, String code, int revision) -> RunResponse`（校验租户、PDF、deleted、累计体积）、`RunService.status(UUID runId) -> RunDetailResponse`；`POST /processing/runs`、`GET /processing/runs/{id}`。
- Consumes: Task 4 的 `Chunker`、`PipelineContext`；Task 2 的 `ProfileService`。

- [ ] **Step 1: 失败测试**：非 PDF、越权、超批次上限、配置缺项都返回 400/403/404 对应错误。
- [ ] **Step 2: 实现创建**：一个事务写 run + items（`max_attempts` 取配置）。
- [ ] **Step 3: 实现执行**：取对象到临时文件 → 跑处理器链 → 同事务写新 generation 的 `file_chunk` 并更新 item/run；失败按 `attempt < maxAttempts` 重试，否则 `failed`，run 汇总 `partial`。
- [ ] **Step 4: 恢复**：启动与每 60s 扫描 `pending` 与超时 `running`，重置后重新提交；`running` 超时计入 attempt。
- [ ] **Step 5: 测试 + 提交** `feat: PDF 批处理运行、重试与恢复`。

### Task 6: 前端接入

**Files:**
- Modify: `frontend/src/components/home/files/`（选择 PDF、选择方案版本、提交、展示状态）
- Modify: `frontend/src/stores/files.ts`、`frontend/src/api/*`
- Test: `frontend/src/stores/*.spec.ts` 或组件测试

- [ ] **Step 1: 失败测试**：store 对「非 PDF / 无方案 / 配置错误 / 超上限」映射到明确提示。
- [ ] **Step 2: 实现 API 调用与交互**：多选 PDF、方案下拉、提交后轮询运行状态。
- [ ] **Step 3: 验证** `pnpm lint && pnpm test && pnpm build`。
- [ ] **Step 4: 提交** `feat: 文件管理接入 PDF 处理运行`。

### Task 7: 文档与全量验证

**Files:**
- Create: `docs/design/pdf-processing.md`（配置字段、状态、接口、错误码、限制）
- Modify: `docs/db/file/spec.md`、`docs/db/file/schema.sql`（新增表与规则，标注现状）
- Create: `deploy/processing/pdf-generic-template.json`（示例模板，复制后发布，不自动生效）

- [ ] **Step 1: 写设计文档与示例模板**：每个字段含义、必填、取值范围、示例。
- [ ] **Step 2: 跑全量**：`cd backend && mvn -B verify`（需 Docker）、`cd frontend && pnpm lint && pnpm test && pnpm build`。
- [ ] **Step 3: 手工冒烟**：启动 8787 的 Xiaomi OCR Web Demo 或 Ollama 直连，按示例模板创建方案 → 上传 PDF → 创建运行 → 查看分片。
- [ ] **Step 4: 提交** `docs: 补充 PDF 处理流程设计与示例配置`。
