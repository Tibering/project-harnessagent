package com.project.harnessagent.ocr.error;

/** 可重试的 OCR 失败：超时、连接失败、429、5xx。 */
public class OcrTransientException extends OcrException {

    public OcrTransientException(String message) {
        super(message);
    }

    public OcrTransientException(String message, Throwable cause) {
        super(message, cause);
    }
}
