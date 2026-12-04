package com.project.harnessagent.mapper.file;

import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** 详情页分片行：不返回向量本体，只返回是否已向量化。 */
@Getter
@Setter
public class FileChunkRow {

    private UUID id;

    private int chunkIndex;

    private Integer tokenCount;

    private String content;

    private boolean vectorized;
}
