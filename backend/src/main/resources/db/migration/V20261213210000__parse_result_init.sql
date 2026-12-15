-- 文档解析结果：一次成功的 PP-StructureV3 解析对应一行
-- 产物：result.json.gz / manifest.json / pages/*.json / crops/*.png 都存在 MinIO
CREATE TABLE document_parse_result (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    file_id         uuid         NOT NULL REFERENCES file (id) ON DELETE CASCADE,
    tenant_id       varchar(32)  NOT NULL,
    job_id          uuid         NOT NULL,
    generation      integer      NOT NULL CHECK (generation >= 1),
    status          varchar(16)  NOT NULL DEFAULT 'succeeded'
                    CHECK (status IN ('succeeded', 'failed', 'deleted')),
    result_key      text         NOT NULL,
    manifest_key    text         NOT NULL,
    page_count      integer      NOT NULL DEFAULT 0 CHECK (page_count >= 0),
    block_count     integer      NOT NULL DEFAULT 0 CHECK (block_count >= 0),
    table_count     integer      NOT NULL DEFAULT 0 CHECK (table_count >= 0),
    formula_count   integer      NOT NULL DEFAULT 0 CHECK (formula_count >= 0),
    image_count     integer      NOT NULL DEFAULT 0 CHECK (image_count >= 0),
    parser_version  varchar(64)  NOT NULL,
    schema_version  varchar(32)  NOT NULL DEFAULT 'layout-parsing-v1',
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    deleted_at      timestamptz
);

CREATE UNIQUE INDEX uq_document_parse_result_job
    ON document_parse_result (job_id);

CREATE INDEX idx_document_parse_result_tenant_created
    ON document_parse_result (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_document_parse_result_file
    ON document_parse_result (file_id, created_at DESC);

CREATE INDEX idx_document_parse_result_purge
    ON document_parse_result (deleted_at)
    WHERE deleted_at IS NOT NULL;
