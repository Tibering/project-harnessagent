package com.project.harnessagent.service.file;

/**
 * 知识库引用查询端口。kb_file 尚未建，接入知识库模块时替换实现。
 */
public interface FileReferenceProvider {

    long countByFile(String fileId);

    static FileReferenceProvider noop() {
        return fileId -> 0;
    }
}
