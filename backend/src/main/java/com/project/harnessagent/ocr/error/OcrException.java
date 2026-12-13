package com.project.harnessagent.ocr.error;

/**
 * OCR 调用失败。message 会直接落到任务错误里，给用户看。
 */
public class OcrException extends RuntimeException {

    public OcrException(String message) {
        super(message);
    }

    public OcrException(String message, Throwable cause) {
        super(message, cause);
    }
}
