package com.project.harnessagent.parse.store;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.harnessagent.storage.FileStorage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import org.springframework.stereotype.Component;

/**
 * 解析产物存储：result.json.gz / manifest.json / pages/*.json / crops/*.png。
 * 对象 key 统一由这里生成，删除按 job 前缀批量清理。
 */
@Component
public class ParseArtifactStore {

    private static final String CONTENT_JSON = "application/json";
    private static final String CONTENT_GZIP = "application/gzip";
    private static final String CONTENT_PNG = "image/png";

    private final FileStorage storage;
    private final ObjectMapper objectMapper;

    public ParseArtifactStore(FileStorage storage, ObjectMapper objectMapper) {
        this.storage = storage;
        this.objectMapper = objectMapper;
    }

    public String prefix(String tenantId, UUID fileId, UUID jobId) {
        return tenantId + "/parse/" + fileId + "/" + jobId + "/";
    }

    public String resultKey(String tenantId, UUID fileId, UUID jobId) {
        return prefix(tenantId, fileId, jobId) + "result.json.gz";
    }

    public String manifestKey(String tenantId, UUID fileId, UUID jobId) {
        return prefix(tenantId, fileId, jobId) + "manifest.json";
    }

    public String pageKey(String tenantId, UUID fileId, UUID jobId, int pageNo) {
        return prefix(tenantId, fileId, jobId) + "pages/" + String.format("%04d", pageNo) + ".json";
    }

    public String cropKey(
            String tenantId, UUID fileId, UUID jobId, int pageNo, int blockIndex, String label) {
        return prefix(tenantId, fileId, jobId)
                + "crops/p" + String.format("%04d", pageNo)
                + "-b" + String.format("%04d", blockIndex)
                + "-" + label + ".png";
    }

    public void putGzipJson(String key, JsonNode node) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(buffer)) {
                gzip.write(objectMapper.writeValueAsBytes(node));
            }
            putBytes(key, buffer.toByteArray(), CONTENT_GZIP);
        } catch (IOException ex) {
            throw new IllegalStateException("压缩解析结果失败", ex);
        }
    }

    public void putJson(String key, JsonNode node) {
        try {
            putBytes(key, objectMapper.writeValueAsBytes(node), CONTENT_JSON);
        } catch (IOException ex) {
            throw new IllegalStateException("序列化解析产物失败", ex);
        }
    }

    public void putCrop(String key, byte[] png) {
        putBytes(key, png, CONTENT_PNG);
    }

    public JsonNode readJson(String key) {
        try (InputStream input = storage.open(key)) {
            return objectMapper.readTree(input);
        } catch (IOException ex) {
            throw new IllegalStateException("读取解析产物失败：" + key, ex);
        }
    }

    public InputStream open(String key) {
        return storage.open(key);
    }

    /** 删除一个 job 前缀下的全部对象；对象不存在时跳过。 */
    public void deletePrefix(String prefix) {
        for (FileStorage.StoredObject object : storage.listObjects()) {
            if (object.key().startsWith(prefix)) {
                storage.delete(object.key());
            }
        }
    }

    private void putBytes(String key, byte[] bytes, String contentType) {
        Path temp = null;
        try {
            temp = Files.createTempFile("parse-", ".tmp");
            try (OutputStream out = Files.newOutputStream(temp)) {
                out.write(bytes);
            }
            storage.put(key, temp, contentType);
        } catch (IOException ex) {
            throw new IllegalStateException("写入解析产物失败：" + key, ex);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响主流程
                }
            }
        }
    }
}
