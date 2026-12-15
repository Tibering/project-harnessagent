package com.project.harnessagent.ocr.request;

import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;

/** 策略（Strategy）：按文件类型构造 OCR 请求体。 */
public interface OcrRequestStrategy {

    boolean supports(String ext);

    LayoutParsingRequest build(byte[] content);
}
