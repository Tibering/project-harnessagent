package com.project.harnessagent.ocr.client;

import com.project.harnessagent.ocr.config.OcrProperties;
import com.project.harnessagent.ocr.error.OcrException;
import com.project.harnessagent.ocr.error.OcrTransientException;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * 装饰器（Decorator）：只对 {@link OcrTransientException} 做有限重试，
 * 不改请求/响应，也不把上游 JSON 转成别的结构。
 */
@Primary
@Component
public class RetryingOcrClient implements OcrClient {

    private static final Logger log = LoggerFactory.getLogger(RetryingOcrClient.class);

    private final OcrClient delegate;
    private final OcrProperties properties;

    public RetryingOcrClient(
            @Qualifier("paddleOcrClient") OcrClient delegate,
            OcrProperties properties) {
        this.delegate = delegate;
        this.properties = properties;
    }

    @Override
    public JsonNode infer(LayoutParsingRequest request) {
        for (int attempt = 0; ; attempt++) {
            try {
                return delegate.infer(request);
            } catch (OcrTransientException ex) {
                if (attempt >= properties.getMaxRetries()) {
                    throw new OcrException(ex.getMessage(), ex);
                }
                log.warn("OCR 上游调用失败，准备重试（{}）：{}", attempt + 1, ex.getMessage());
                sleep();
            }
        }
    }

    private static void sleep() {
        try {
            Thread.sleep(Duration.ofSeconds(1).toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
