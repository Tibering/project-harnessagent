package com.project.harnessagent.service.file;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.project.harnessagent.config.FileStorageProperties;
import com.project.harnessagent.dto.file.FileChunkResponse;
import com.project.harnessagent.dto.file.FileResponse;
import com.project.harnessagent.dto.file.PageResponse;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.mapper.file.FileChunkMapper;
import com.project.harnessagent.mapper.file.FileChunkRow;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.mapper.file.FileRow;
import com.project.harnessagent.mapper.file.IngestTaskMapper;
import com.project.harnessagent.parse.service.ParseResultService;
import com.project.harnessagent.storage.FileStorage;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 文件查询与删除/恢复/清理。分片与向量化在下一阶段接入。
 */
@Service
public class FileService {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final Set<String> PROCESSING = Set.of("chunking", "embedding");
    private static final int LIST_MAX_SIZE = 100;

    private final FileMapper fileMapper;
    private final FileChunkMapper chunkMapper;
    private final IngestTaskMapper taskMapper;
    private final FileStorage storage;
    private final FileReferenceProvider referenceProvider;
    private final FileStorageProperties properties;
    private final ParseResultService parseResultService;
    private final TenantContext tenantContext;
    private final TransactionTemplate transactionTemplate;

    public FileService(
            FileMapper fileMapper,
            FileChunkMapper chunkMapper,
            IngestTaskMapper taskMapper,
            FileStorage storage,
            FileReferenceProvider referenceProvider,
            FileStorageProperties properties,
            ParseResultService parseResultService,
            TenantContext tenantContext,
            TransactionTemplate transactionTemplate) {
        this.fileMapper = fileMapper;
        this.chunkMapper = chunkMapper;
        this.taskMapper = taskMapper;
        this.storage = storage;
        this.referenceProvider = referenceProvider;
        this.properties = properties;
        this.parseResultService = parseResultService;
        this.tenantContext = tenantContext;
        this.transactionTemplate = transactionTemplate;
    }

    public PageResponse<FileResponse> list(String view, String status, String keyword,
            int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), LIST_MAX_SIZE);
        boolean trash = "trash".equalsIgnoreCase(view);
        IPage<FileRow> result = fileMapper.selectFilePage(
                new Page<>(safePage, safeSize),
                tenantContext.tenantId(),
                trash,
                status,
                keyword == null ? null : keyword.trim());
        List<FileResponse> items = new ArrayList<>(result.getRecords().size());
        for (FileRow row : result.getRecords()) {
            items.add(toResponse(row));
        }
        return new PageResponse<>(items, safePage, safeSize, result.getTotal());
    }

    public FileResponse detail(UUID id) {
        FileEntity file = requireFile(id);
        return toResponse(file, chunkMapper.countLatest(id));
    }

    public FileContent content(UUID id) {
        FileEntity file = requireFile(id);
        if (file.getDeletedAt() != null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件不存在");
        }
        if (file.getStorageKey() == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件内容不存在");
        }
        try {
            return new FileContent(storage.open(file.getStorageKey()), file.getSizeBytes(),
                    file.getName(), file.getMime());
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取文件失败");
        }
    }

    public record FileContent(java.io.InputStream stream, long size, String fileName, String contentType) {
    }

    public PageResponse<FileChunkResponse> chunks(UUID id, int page, int size) {
        requireFile(id);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), LIST_MAX_SIZE);
        IPage<FileChunkRow> result = chunkMapper.selectChunkPage(
                new Page<>(safePage, safeSize), id);
        List<FileChunkResponse> items = result.getRecords().stream()
                .map(row -> new FileChunkResponse(
                        row.getId().toString(),
                        row.getChunkIndex(),
                        row.getTokenCount() == null ? 0 : row.getTokenCount(),
                        row.getContent(),
                        row.isVectorized()))
                .toList();
        return new PageResponse<>(items, safePage, safeSize, result.getTotal());
    }

    public FileResponse delete(UUID id) {
        FileEntity file = requireFile(id);
        if (file.getDeletedAt() != null) {
            throw new BizException(ErrorCode.CONFLICT, "文件已在回收站");
        }
        if (PROCESSING.contains(file.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "文件正在处理，暂时不能删除");
        }
        long references = referenceProvider.countByFile(id.toString());
        if (references > 0) {
            throw new BizException(ErrorCode.FILE_REFERENCED,
                    "文件被 " + references + " 个知识库引用，无法删除");
        }
        int updated = fileMapper.softDelete(id, tenantContext.tenantId(), tenantContext.operatorName());
        if (updated == 0) {
            FileEntity current = requireFile(id);
            if (current.getDeletedAt() == null && PROCESSING.contains(current.getStatus())) {
                throw new BizException(ErrorCode.CONFLICT, "文件正在处理，暂时不能删除");
            }
            throw new BizException(ErrorCode.CONFLICT, "文件状态已变化，请刷新后重试");
        }
        return detail(id);
    }

    public FileResponse restore(UUID id) {
        FileEntity file = requireFile(id);
        if (file.getDeletedAt() == null) {
            throw new BizException(ErrorCode.CONFLICT, "文件不在回收站");
        }
        boolean conflict = fileMapper.exists(new LambdaQueryWrapper<FileEntity>()
                .eq(FileEntity::getTenantId, file.getTenantId())
                .eq(FileEntity::getContentHash, file.getContentHash())
                .isNull(FileEntity::getDeletedAt)
                .ne(FileEntity::getId, id));
        if (conflict) {
            throw new BizException(ErrorCode.FILE_CONFLICT_ON_RESTORE,
                    "同租户已有相同内容的文件，无法恢复");
        }
        try {
            int updated = fileMapper.restore(id, tenantContext.tenantId(), tenantContext.operatorName());
            if (updated == 0) {
                throw new BizException(ErrorCode.CONFLICT, "文件状态已变化，请刷新后重试");
            }
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.FILE_CONFLICT_ON_RESTORE,
                    "同租户已有相同内容的文件，无法恢复");
        }
        return detail(id);
    }

    public void purge(UUID id) {
        FileEntity file = requireFile(id);
        if (file.getDeletedAt() == null) {
            throw new BizException(ErrorCode.CONFLICT, "只有回收站中的文件可以彻底删除");
        }
        if (referenceProvider.countByFile(id.toString()) > 0) {
            throw new BizException(ErrorCode.FILE_REFERENCED, "文件仍被知识库引用，无法彻底删除");
        }
        hardDelete(file);
    }

    /** 定时任务：清理软删满保留期的文件，返回本轮处理条数（R-014）。 */
    public int purgeExpired() {
        OffsetDateTime before = OffsetDateTime.now().minusDays(properties.getRetentionDays());
        List<FileMapper.ExpiredFileRow> rows = fileMapper.selectExpired(before, 100);
        int removed = 0;
        for (FileMapper.ExpiredFileRow row : rows) {
            try {
                hardDelete(row.getId(), row.getStorageKey());
                removed++;
            } catch (RuntimeException ex) {
                log.warn("清理文件失败，留待下一轮：{}", row.getId(), ex);
            }
        }
        return removed;
    }

    /** 定时任务：删除 24 小时以上、库中已无引用的对象（R-021）。 */
    public int sweepOrphanObjects() {
        Instant cutoff = Instant.now().minus(24, ChronoUnit.HOURS);
        Set<String> known = new HashSet<>(fileMapper.selectAllStorageKeys());
        int removed = 0;
        for (FileStorage.StoredObject object : storage.listObjects()) {
            boolean stale = object.lastModified() == null || !object.lastModified().isAfter(cutoff);
            if (stale && !known.contains(object.key())) {
                try {
                    storage.delete(object.key());
                    removed++;
                } catch (RuntimeException ex) {
                    log.warn("删除孤儿对象失败，留待下一轮：{}", object.key(), ex);
                }
            }
        }
        return removed;
    }

    private void hardDelete(FileEntity file) {
        hardDelete(file.getId(), file.getStorageKey());
    }

    private void hardDelete(UUID id, String storageKey) {
        try {
            parseResultService.deleteByFile(id);
        } catch (RuntimeException ex) {
            log.warn("清理解析结果失败，留待对账：{}", id, ex);
        }
        transactionTemplate.executeWithoutResult(status -> {
            chunkMapper.hardDeleteByFile(id);
            taskMapper.hardDeleteByFile(id);
            fileMapper.deleteById(id);
        });
        // 内容寻址：同 key 可能被“软删后重新上传”的另一条记录共享，仍有引用就不删对象。
        if (fileMapper.countByStorageKey(storageKey) > 0) {
            return;
        }
        try {
            storage.delete(storageKey);
        } catch (RuntimeException ex) {
            // DB 已删；对象留给每日对账，避免因为对象存储抖动让业务失败（R-021）。
            log.warn("删除对象失败，等待对账：{}", storageKey, ex);
        }
    }

    private FileEntity requireFile(UUID id) {
        FileEntity file = fileMapper.selectOne(new LambdaQueryWrapper<FileEntity>()
                .eq(FileEntity::getId, id)
                .eq(FileEntity::getTenantId, tenantContext.tenantId())
                .last("limit 1"));
        if (file == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件不存在");
        }
        return file;
    }

    private FileResponse toResponse(FileRow row) {
        int references = (int) referenceProvider.countByFile(row.getId().toString());
        return new FileResponse(
                row.getId().toString(),
                row.getName(),
                row.getExt(),
                row.getSizeBytes(),
                row.getUploaderName(),
                row.getStatus(),
                references,
                List.of(),
                row.getChunkCount(),
                FileTimes.format(row.getCreatedAt()),
                row.getLastOperatorName(),
                FileTimes.format(row.getLastOperatedAt()),
                FileTimes.format(row.getDeletedAt()),
                null);
    }

    private FileResponse toResponse(FileEntity file, long chunkCount) {
        int references = (int) referenceProvider.countByFile(file.getId().toString());
        return new FileResponse(
                file.getId().toString(),
                file.getName(),
                file.getExt(),
                file.getSizeBytes(),
                file.getUploaderName(),
                file.getStatus(),
                references,
                List.of(),
                (int) chunkCount,
                FileTimes.format(file.getCreatedAt()),
                file.getLastOperatorName(),
                FileTimes.format(file.getLastOperatedAt()),
                FileTimes.format(file.getDeletedAt()),
                file.getFailureReason());
    }
}
