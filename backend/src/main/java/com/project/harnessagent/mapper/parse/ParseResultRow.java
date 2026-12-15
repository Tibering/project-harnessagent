package com.project.harnessagent.mapper.parse;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** 内容管理列表行：parse_result + file 展示字段。 */
@Getter
@Setter
public class ParseResultRow {

    private UUID id;

    private UUID fileId;

    private String fileName;

    private String ext;

    private UUID jobId;

    private int generation;

    private int pageCount;

    private int blockCount;

    private int tableCount;

    private int formulaCount;

    private int imageCount;

    private String parserVersion;

    private OffsetDateTime createdAt;
}
