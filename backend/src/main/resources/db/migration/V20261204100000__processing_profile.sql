-- PDF 处理：流程方案、不可变版本、批次运行、运行项、OCR 中间结果
-- 依据：docs/superpowers/plans/2026-12-04-pdf-processing-pipeline.md
-- 约定：配置以 text 保存完整 JSON（版本内不可变），校验由应用层完成；
--      已执行迁移不得回改，后续变更另起版本号。

CREATE TABLE processing_profile (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   varchar(32)  NOT NULL,
    code        varchar(64)  NOT NULL,
    name        varchar(128) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_profile_tenant_code
    ON processing_profile (tenant_id, code);

CREATE TABLE processing_profile_version (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    profile_id    uuid         NOT NULL REFERENCES processing_profile (id),
    revision      integer      NOT NULL CHECK (revision >= 1),
    configuration text         NOT NULL CHECK (length(configuration) > 0),
    checksum      char(64)     NOT NULL,
    created_by    varchar(64)  NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_profile_version_revision
    ON processing_profile_version (profile_id, revision);

CREATE TABLE processing_run (
    id                 uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          varchar(32)  NOT NULL,
    profile_version_id uuid         NOT NULL REFERENCES processing_profile_version (id),
    file_count         integer      NOT NULL CHECK (file_count > 0),
    total_bytes        bigint       NOT NULL CHECK (total_bytes > 0),
    status             varchar(16)  NOT NULL DEFAULT 'pending'
                       CHECK (status IN ('pending', 'running', 'succeeded', 'partial', 'failed')),
    created_by         varchar(64)  NOT NULL,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    finished_at        timestamptz
);

CREATE INDEX idx_run_tenant_created
    ON processing_run (tenant_id, created_at DESC);

CREATE TABLE processing_run_item (
    id             uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id         uuid         NOT NULL REFERENCES processing_run (id),
    tenant_id      varchar(32)  NOT NULL,
    file_id        uuid         NOT NULL REFERENCES file (id),
    status         varchar(16)  NOT NULL DEFAULT 'pending'
                   CHECK (status IN ('pending', 'running', 'succeeded', 'failed')),
    stage          varchar(64),
    attempt        integer      NOT NULL DEFAULT 0 CHECK (attempt >= 0),
    max_attempts   integer      NOT NULL CHECK (max_attempts >= 1),
    generation     integer      CHECK (generation IS NULL OR generation >= 1),
    chunk_count    integer      CHECK (chunk_count IS NULL OR chunk_count >= 0),
    failure_reason text,
    started_at     timestamptz,
    finished_at    timestamptz,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_run_item_file
    ON processing_run_item (run_id, file_id);

CREATE INDEX idx_run_item_status
    ON processing_run_item (status, updated_at);

CREATE TABLE processing_ocr_cache (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     varchar(32)  NOT NULL,
    file_id       uuid         NOT NULL REFERENCES file (id),
    page_no       integer      NOT NULL CHECK (page_no >= 1),
    content_hash  char(64)     NOT NULL,
    render_key    char(64)     NOT NULL,
    content       text         NOT NULL CHECK (length(content) > 0),
    created_at    timestamptz  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_ocr_cache_page
    ON processing_ocr_cache (file_id, page_no, content_hash, render_key);

COMMENT ON TABLE processing_profile IS 'PDF 处理流程方案；租户内 code 唯一';
COMMENT ON TABLE processing_profile_version IS '方案的不可变版本；configuration 为完整 JSON';
COMMENT ON TABLE processing_run IS '一次批量处理运行；批次体积上限来自所选版本';
COMMENT ON TABLE processing_run_item IS '运行内单个文件的处理状态；单文件失败不影响同批其他文件';
COMMENT ON TABLE processing_ocr_cache IS 'OCR 中间结果缓存；同一页同输入同渲染参数复用';
