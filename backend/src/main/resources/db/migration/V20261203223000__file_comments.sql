-- 文件域：表与字段注释
-- 仅添加 COMMENT，不改结构、不加列、不动数据（L0 变更）。
-- 之前的迁移已执行，注释只能通过新增迁移补；不要回改 V20261125192341。
-- 与 docs/db/file/schema.sql 的注释保持一致。

COMMENT ON TABLE file IS '文件记录：元数据、存储位置、摄取状态；字节存 MinIO';
COMMENT ON COLUMN file.id IS '主键';
COMMENT ON COLUMN file.tenant_id IS '租户标识；同租户内按 content_hash 去重';
COMMENT ON COLUMN file.name IS '原始文件名，不保证唯一';
COMMENT ON COLUMN file.ext IS '扩展名，白名单 txt/md/pdf/docx';
COMMENT ON COLUMN file.mime IS '服务端嗅探得到的 MIME，与扩展名双重校验';
COMMENT ON COLUMN file.size_bytes IS '字节数，上限 20MB';
COMMENT ON COLUMN file.content_hash IS '内容 sha256，用于去重与内容寻址存储';
COMMENT ON COLUMN file.storage_key IS 'MinIO 对象键：{tenant_id}/{yyyyMM}/{sha256}.{ext}';
COMMENT ON COLUMN file.status IS '摄取状态：pending/chunking/chunked/embedding/ready/failed';
COMMENT ON COLUMN file.active_chunk_generation IS '当前可检索的分片批次号；0 表示还没有可用批次';
COMMENT ON COLUMN file.uploader_id IS '上传者用户 ID；历史数据可能为空';
COMMENT ON COLUMN file.uploader_name IS '上传者显示名，冗余便于列表展示';
COMMENT ON COLUMN file.last_operator_name IS '最后一次操作人显示名';
COMMENT ON COLUMN file.last_operated_at IS '最后一次操作时间';
COMMENT ON COLUMN file.chunk_spec_version IS '分片参数版本，如 para500-overlap50-punct-v1；与当前配置不一致视为需重建';
COMMENT ON COLUMN file.parser_version IS '解析器版本，如 tika-x.y/pdfbox-x.y；与当前配置不一致视为需重建';
COMMENT ON COLUMN file.failure_reason IS '最近一次失败原因，成功或重置后清空';
COMMENT ON COLUMN file.embedding_model IS '向量模型名；当前未写入，模型信息以分片表为准';
COMMENT ON COLUMN file.embedding_dim IS '向量维度；当前未写入';
COMMENT ON COLUMN file.created_at IS '创建时间';
COMMENT ON COLUMN file.updated_at IS '更新时间';
COMMENT ON COLUMN file.deleted_at IS '软删时间；非空表示在回收站，满 30 天后物理清理';

COMMENT ON TABLE file_chunk IS '文件分片：切分结果与向量；当前无写入路径，为解析/分片阶段预留';
COMMENT ON COLUMN file_chunk.id IS '主键';
COMMENT ON COLUMN file_chunk.file_id IS '所属文件';
COMMENT ON COLUMN file_chunk.tenant_id IS '租户标识，与所属文件一致';
COMMENT ON COLUMN file_chunk.generation IS '分片批次号；重新分片时取该文件历史最大值加 1';
COMMENT ON COLUMN file_chunk.chunk_index IS '批次内分片序号，从 1 开始';
COMMENT ON COLUMN file_chunk.content IS '分片正文';
COMMENT ON COLUMN file_chunk.char_count IS '分片字符数，与 content 长度一致';
COMMENT ON COLUMN file_chunk.token_count IS '模型分词数；未知时为空';
COMMENT ON COLUMN file_chunk.embedding IS '文本向量，1024 维；当前未写入';
COMMENT ON COLUMN file_chunk.embedding_model IS '生成本条向量的模型名';
COMMENT ON COLUMN file_chunk.embedding_dim IS '生成本条向量的维度';
COMMENT ON COLUMN file_chunk.created_at IS '创建时间';
COMMENT ON COLUMN file_chunk.deleted_at IS '软删时间；非空表示不参与检索';

COMMENT ON TABLE ingest_task IS '摄取任务：分片与向量化的执行记录；当前无写入路径';
COMMENT ON COLUMN ingest_task.id IS '主键';
COMMENT ON COLUMN ingest_task.file_id IS '所属文件';
COMMENT ON COLUMN ingest_task.tenant_id IS '租户标识，与所属文件一致';
COMMENT ON COLUMN ingest_task.generation IS '任务写入或向量化的目标批次号';
COMMENT ON COLUMN ingest_task.type IS '任务类型：chunk 分片 / embed 向量化';
COMMENT ON COLUMN ingest_task.status IS '任务状态：pending/running/succeeded/failed';
COMMENT ON COLUMN ingest_task.attempt IS '已尝试次数，从 0 开始';
COMMENT ON COLUMN ingest_task.max_attempts IS '最大尝试次数，默认 3';
COMMENT ON COLUMN ingest_task.error_message IS '最近一次失败信息';
COMMENT ON COLUMN ingest_task.started_at IS '开始执行时间';
COMMENT ON COLUMN ingest_task.finished_at IS '结束时间，成功或最终失败时写入';
COMMENT ON COLUMN ingest_task.created_at IS '创建时间';
COMMENT ON COLUMN ingest_task.updated_at IS '更新时间';
