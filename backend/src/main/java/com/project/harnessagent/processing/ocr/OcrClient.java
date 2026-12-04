package com.project.harnessagent.processing.ocr;

/** 识别一页 PNG 的文本；实现可替换为替身用于测试。 */
public interface OcrClient {

    String recognize(byte[] png, OcrParams params) throws Exception;
}
