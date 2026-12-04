package com.project.harnessagent.processing;

import com.project.harnessagent.entity.processing.ProcessingOcrCacheEntity;
import com.project.harnessagent.mapper.processing.ProcessingOcrCacheMapper;
import com.project.harnessagent.processing.ocr.OcrCacheStore;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/** 基于 processing_ocr_cache 的 OCR 缓存。 */
@Component
public class OcrCacheRepository implements OcrCacheStore {

    private final ProcessingOcrCacheMapper mapper;

    public OcrCacheRepository(ProcessingOcrCacheMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<String> find(UUID fileId, String contentHash, int pageNo, String renderKey) {
        ProcessingOcrCacheEntity cached = mapper.selectCached(
                fileId, pageNo, contentHash, renderKey);
        return Optional.ofNullable(cached).map(ProcessingOcrCacheEntity::getContent);
    }

    @Override
    public void save(UUID fileId, String tenantId, String contentHash, int pageNo,
            String renderKey, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        ProcessingOcrCacheEntity entity = new ProcessingOcrCacheEntity();
        entity.setId(UUID.randomUUID());
        entity.setTenantId(tenantId);
        entity.setFileId(fileId);
        entity.setPageNo(pageNo);
        entity.setContentHash(contentHash);
        entity.setRenderKey(renderKey);
        entity.setContent(text);
        entity.setCreatedAt(OffsetDateTime.now());
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            // 并发同页识别：先写入者胜出，后写入者内容一致，忽略。
        }
    }
}
