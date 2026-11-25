package com.project.harnessagent.service.file;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.project.harnessagent.config.FileStorageProperties;
import com.project.harnessagent.dto.file.FileResponse;
import com.project.harnessagent.dto.file.UploadResponse;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.mapper.file.FileChunkMapper;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.storage.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 上传流程（D-25 / D-29）：临时文件 → sha256 → 去重 → MinIO → 落库。
 */
@Service
public class FileUploadService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadService.class);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private final FileMapper fileMapper;
    private final FileChunkMapper chunkMapper;
    private final FileStorage storage;
    private final FileValidator validator;
    private final FileStorageProperties properties;
    private final TenantContext tenantContext;
    private final TransactionTemplate transactionTemplate;
    /** 按租户隔离的上传并发；租户数量可控，暂不做淘汰。 */
    private final ConcurrentHashMap<String, Semaphore> tenantSlots = new ConcurrentHashMap<>();
    private final int uploadConcurrency;

    public FileUploadService(
            FileMapper fileMapper,
            FileChunkMapper chunkMapper,
            FileStorage storage,
            FileValidator validator,
            FileStorageProperties properties,
            TenantContext tenantContext,
            TransactionTemplate transactionTemplate) {
        this.fileMapper = fileMapper;
        this.chunkMapper = chunkMapper;
        this.storage = storage;
        this.validator = validator;
        this.properties = properties;
        this.tenantContext = tenantContext;
        this.transactionTemplate = transactionTemplate;
        this.uploadConcurrency = Math.max(1, properties.getUploadConcurrency());
    }

    public UploadResponse upload(MultipartFile multipart) {
        Semaphore slots = tenantSlots.computeIfAbsent(
                tenantContext.tenantId(), key -> new Semaphore(uploadConcurrency));
        if (!slots.tryAcquire()) {
            throw new BizException(ErrorCode.RATE_LIMITED, "上传并发已满，请稍后重试");
        }
        try {
            return doUpload(multipart);
        } finally {
            slots.release();
        }
    }

    private UploadResponse doUpload(MultipartFile multipart) {
        String tenantId = tenantContext.tenantId();
        String operator = tenantContext.operatorName();
        String name = sanitizeName(multipart.getOriginalFilename());
        if (name.length() > 255) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "文件名不能超过 255 个字符");
        }
        String ext = validator.requireSupportedExtension(name);
        validator.requireWithinLimit(multipart.getSize());

        Path temp = null;
        String storageKey = null;
        try {
            temp = Files.createTempFile("upload-", ".tmp");
            String hash = copyAndHash(multipart.getInputStream(), temp, properties.getMaxBytes());
            String mime = validator.detectMime(temp);
            validator.requireMimeMatches(ext, mime);

            FileEntity existing = findLiveByHash(tenantId, hash);
            if (existing != null) {
                reuseIfFailed(existing, operator);
                return new UploadResponse(toResponse(existing, chunkMapper.countLatest(existing.getId())), true);
            }

            storageKey = buildKey(tenantId, hash, ext);
            storage.put(storageKey, temp, mime);

            FileEntity entity = newEntity(tenantId, name, ext, mime, multipart.getSize(),
                    hash, storageKey, operator);
            try {
                fileMapper.insert(entity);
            } catch (DuplicateKeyException ex) {
                // 并发同 hash：key 是内容寻址的，和已存记录指向同一个对象，不能删（R-017）。
                FileEntity winner = findLiveByHash(tenantId, hash);
                if (winner == null) {
                    throw ex;
                }
                reuseIfFailed(winner, operator);
                return new UploadResponse(
                        toResponse(winner, chunkMapper.countLatest(winner.getId())), true);
            } catch (RuntimeException ex) {
                deleteObjectIfUnreferenced(storageKey);
                throw ex;
            }
            return new UploadResponse(toResponse(entity, 0), false);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取上传文件失败");
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ex) {
                    log.warn("清理临时文件失败：{}", temp, ex);
                }
            }
        }
    }

    private void deleteObjectIfUnreferenced(String key) {
        if (fileMapper.countByStorageKey(key) > 0) {
            return;
        }
        deleteQuietly(key);
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException ex) {
            log.warn("清理对象失败，等待物料对账：{}", key, ex);
        }
    }

    private void reuseIfFailed(FileEntity existing, String operator) {
        if (!"failed".equals(existing.getStatus())) {
            return;
        }
        // D-29：复用失败记录时清掉半成品，回到 pending。
        transactionTemplate.executeWithoutResult(status -> {
            chunkMapper.softDeleteInactive(existing.getId(), existing.getActiveChunkGeneration());
            fileMapper.resetToPending(existing.getId(), operator);
        });
        existing.setStatus("pending");
        existing.setFailureReason(null);
        existing.setLastOperatorName(operator);
        existing.setLastOperatedAt(OffsetDateTime.now());
    }

    private FileEntity findLiveByHash(String tenantId, String hash) {
        return fileMapper.selectOne(new LambdaQueryWrapper<FileEntity>()
                .eq(FileEntity::getTenantId, tenantId)
                .eq(FileEntity::getContentHash, hash)
                .isNull(FileEntity::getDeletedAt)
                .last("limit 1"));
    }

    private FileEntity newEntity(
            String tenantId,
            String name,
            String ext,
            String mime,
            long size,
            String hash,
            String storageKey,
            String operator) {
        OffsetDateTime now = OffsetDateTime.now();
        FileEntity entity = new FileEntity();
        entity.setId(UUID.randomUUID());
        entity.setTenantId(tenantId);
        entity.setName(name);
        entity.setExt(ext);
        entity.setMime(mime);
        entity.setSizeBytes(size);
        entity.setContentHash(hash);
        entity.setStorageKey(storageKey);
        entity.setStatus("pending");
        entity.setActiveChunkGeneration(0);
        entity.setUploaderId(tenantContext.operatorId());
        entity.setUploaderName(operator);
        entity.setLastOperatorName(operator);
        entity.setLastOperatedAt(now);
        entity.setChunkSpecVersion(properties.getChunkSpecVersion());
        entity.setParserVersion(properties.getParserVersion());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return entity;
    }

    private String copyAndHash(InputStream input, Path target, long limit) throws IOException {
        MessageDigest digest = sha256();
        long total = 0;
        try (DigestInputStream in = new DigestInputStream(input, digest);
                OutputStream out = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                total += read;
                if (total > limit) {
                    throw new BizException(ErrorCode.FILE_TOO_LARGE,
                            "单个文件不能超过 " + limit / 1024 / 1024 + "MB");
                }
                out.write(buffer, 0, read);
            }
        }
        if (total == 0) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "文件为空");
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    private String buildKey(String tenantId, String hash, String ext) {
        String month = OffsetDateTime.now().atZoneSameInstant(ZoneId.of("Asia/Shanghai"))
                .format(MONTH);
        return tenantId + "/" + month + "/" + hash + "." + ext;
    }

    private static String sanitizeName(String original) {
        if (original == null || original.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "缺少文件名");
        }
        String name = original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.trim();
        if (name.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "缺少文件名");
        }
        return name;
    }

    private FileResponse toResponse(FileEntity entity, long chunkCount) {
        return new FileResponse(
                entity.getId().toString(),
                entity.getName(),
                entity.getExt(),
                entity.getSizeBytes(),
                entity.getUploaderName(),
                entity.getStatus(),
                0,
                java.util.List.of(),
                (int) chunkCount,
                FileTimes.format(entity.getCreatedAt()),
                entity.getLastOperatorName(),
                FileTimes.format(entity.getLastOperatedAt()),
                FileTimes.format(entity.getDeletedAt()),
                entity.getFailureReason());
    }
}
