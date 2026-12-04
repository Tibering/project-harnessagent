package com.project.harnessagent.processing.ocr;

import java.util.Optional;
import java.util.UUID;

/** OCR 中间结果缓存端口：同一页同输入同渲染参数复用，保证重跑一致。 */
public interface OcrCacheStore {

    Optional<String> find(UUID fileId, String contentHash, int pageNo, String renderKey);

    void save(UUID fileId, String tenantId, String contentHash, int pageNo,
            String renderKey, String text);
}
