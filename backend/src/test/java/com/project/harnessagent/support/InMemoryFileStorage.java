package com.project.harnessagent.support;

import com.project.harnessagent.storage.FileStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 集成测试用的内存存储，避免测试依赖 MinIO 容器。 */
public class InMemoryFileStorage implements FileStorage {

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

    @Override
    public void ensureBucket() {
        // 内存实现无需建桶
    }

    @Override
    public void put(String key, Path file, String contentType) {
        try {
            objects.put(key, Files.readAllBytes(file));
        } catch (IOException ex) {
            throw new IllegalStateException("读取临时文件失败", ex);
        }
    }

    @Override
    public void delete(String key) {
        objects.remove(key);
    }

    @Override
    public void get(String key, Path target) {
        byte[] bytes = objects.get(key);
        if (bytes == null) {
            throw new IllegalStateException("对象不存在：" + key);
        }
        try {
            Files.write(target, bytes);
        } catch (IOException ex) {
            throw new IllegalStateException("写入临时文件失败", ex);
        }
    }

    @Override
    public List<StoredObject> listObjects() {
        return objects.keySet().stream()
                .map(key -> new StoredObject(key, Instant.now()))
                .toList();
    }

    public byte[] get(String key) {
        return objects.get(key);
    }

    public int size() {
        return objects.size();
    }
}
