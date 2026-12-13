package com.project.harnessagent.ocr.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;

/** 文档解析端口；实现见 {@link PaddleOcrClient}，重试装饰见 {@link RetryingOcrClient}。 */
public interface OcrClient {

    /** 同步调用；返回上游 /layout-parsing 的完整 JSON（不裁剪、不转换）。 */
    JsonNode infer(LayoutParsingRequest request);
}
