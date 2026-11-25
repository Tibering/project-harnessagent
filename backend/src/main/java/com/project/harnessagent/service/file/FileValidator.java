package com.project.harnessagent.service.file;

import com.project.harnessagent.config.FileStorageProperties;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

/**
 * 上传校验（R-008 / R-015）：扩展名白名单 + 体积上限 + Tika MIME 嗅探。
 */
@Component
public class FileValidator {

    private static final Map<String, Set<String>> ALLOWED_MIME = Map.of(
            "txt", Set.of("text/plain"),
            "md", Set.of("text/plain", "text/markdown", "text/x-web-markdown"),
            "pdf", Set.of("application/pdf"),
            "docx", Set.of(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/x-tika-ooxml"));

    private final Tika tika = new Tika();
    private final FileStorageProperties properties;

    public FileValidator(FileStorageProperties properties) {
        this.properties = properties;
    }

    public String requireSupportedExtension(String filename) {
        String ext = extensionOf(filename);
        if (ext.isEmpty() || !ALLOWED_MIME.containsKey(ext)) {
            throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED,
                    "仅支持 txt / md / pdf / docx");
        }
        return ext;
    }

    public void requireWithinLimit(long size) {
        if (size <= 0) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "文件为空");
        }
        if (size > properties.getMaxBytes()) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE,
                    "单个文件不能超过 " + properties.getMaxBytes() / 1024 / 1024 + "MB");
        }
    }

    public String detectMime(Path path) {
        try {
            return tika.detect(path.toFile());
        } catch (IOException ex) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "无法识别文件类型");
        }
    }

    public void requireMimeMatches(String ext, String mime) {
        Set<String> allowed = ALLOWED_MIME.getOrDefault(ext, Set.of());
        if (!allowed.contains(mime)) {
            throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED,
                    "文件内容与扩展名不匹配：" + mime);
        }
    }

    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 || dot == filename.length() - 1
                ? ""
                : filename.substring(dot + 1).toLowerCase();
    }
}
