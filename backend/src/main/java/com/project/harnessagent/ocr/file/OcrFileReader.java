package com.project.harnessagent.ocr.file;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.service.file.TenantContext;
import com.project.harnessagent.storage.FileStorage;
import java.io.InputStream;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * OCR 自己读文件，不往文件域服务里加方法。
 * 异步线程拿不到 ThreadLocal 身份，所以 open 显式接收 tenantId。
 */
@Component
public class OcrFileReader {

    private static final Logger log = LoggerFactory.getLogger(OcrFileReader.class);
    private static final Set<String> EXTENSIONS =
            Set.of("pdf", "png", "jpg", "jpeg", "tif", "tiff", "bmp");

    private final FileMapper fileMapper;
    private final FileStorage storage;
    private final TenantContext tenantContext;

    public OcrFileReader(FileMapper fileMapper, FileStorage storage, TenantContext tenantContext) {
        this.fileMapper = fileMapper;
        this.storage = storage;
        this.tenantContext = tenantContext;
    }

    public OcrFile meta(UUID fileId) {
        return meta(fileId, tenantContext.tenantId());
    }

    public OcrFile meta(UUID fileId, String tenantId) {
        FileEntity file = require(fileId, tenantId);
        String ext = file.getExt() == null ? "" : file.getExt().toLowerCase();
        if (!EXTENSIONS.contains(ext)) {
            throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED, "仅支持 PDF 或图片 OCR");
        }
        return new OcrFile(file.getName(), ext);
    }

    public InputStream open(UUID fileId, String tenantId) {
        FileEntity file = require(fileId, tenantId);
        if (file.getStorageKey() == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件内容不存在");
        }
        log.debug("OCR 读取对象：fileId={}, tenant={}, size={}", fileId, tenantId, file.getSizeBytes());
        try {
            return storage.open(file.getStorageKey());
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取文件失败");
        }
    }

    private FileEntity require(UUID fileId, String tenantId) {
        FileEntity file = fileMapper.selectOne(new LambdaQueryWrapper<FileEntity>()
                .eq(FileEntity::getId, fileId)
                .eq(FileEntity::getTenantId, tenantId)
                .last("limit 1"));
        if (file == null || file.getDeletedAt() != null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件不存在");
        }
        return file;
    }

    public record OcrFile(String fileName, String ext) {
    }
}
