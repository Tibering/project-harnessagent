package com.project.harnessagent.storage;

import java.nio.file.Path;
import java.util.List;

/**
 * 原始字节的存储端口。当前只有 MinIO 实现；换实现不影响业务层。
 */
public interface FileStorage {

    /** 启动时确认桶可用；不存在则创建私有桶。 */
    void ensureBucket();

    /**
     * 写入对象。key 由内容寻址生成，重复写入同 key 是幂等的。
     */
    void put(String key, Path file, String contentType);

    /** 删除对象；对象不存在不报错。 */
    void delete(String key);

    /** 下载对象到本地文件；不存在时抛异常。 */
    void get(String key, Path target);

    /** 列出桶内全部对象，供孤儿对账使用。 */
    List<StoredObject> listObjects();

    record StoredObject(String key, java.time.Instant lastModified) {
    }
}
