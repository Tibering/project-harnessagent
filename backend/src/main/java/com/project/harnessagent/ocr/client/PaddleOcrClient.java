package com.project.harnessagent.ocr.client;

import com.project.harnessagent.ocr.config.OcrProperties;
import com.project.harnessagent.ocr.error.OcrException;
import com.project.harnessagent.ocr.error.OcrTransientException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 适配器（Adapter）：把 PaddleX 的 HTTP 协议适配成 {@link OcrClient} 端口。
 *
 * <p>只负责一次调用和协议语义，重试由 {@link RetryingOcrClient} 装饰。
 */
@Component
public class PaddleOcrClient implements OcrClient {

    private static final Logger log = LoggerFactory.getLogger(PaddleOcrClient.class);
    private static final int SNIPPET_LENGTH = 200;

    private final OcrProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final URI endpoint;

    public PaddleOcrClient(OcrProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.getConnectTimeout())
                .build();
        String base = properties.getBaseUrl();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String path = properties.getPath();
        this.endpoint = URI.create(base + (path.startsWith("/") ? path : "/" + path));
    }

    @Override
    public JsonNode infer(LayoutParsingRequest request) {
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(request);
        } catch (IOException ex) {
            throw new OcrException("序列化 OCR 请求失败", ex);
        }

        HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
                .timeout(properties.getRequestTimeout())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        log.debug("OCR 上游请求：fileType={}, bytes={}, endpoint={}",
                request.getFileType(), body.length, endpoint);
        long startedNanos = System.nanoTime();
        HttpResponse<byte[]> response;
        try {
            response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofByteArray());
        } catch (HttpTimeoutException ex) {
            throw new OcrTransientException(
                    "OCR 上游超时（" + properties.getRequestTimeout().toSeconds() + "s）", ex);
        } catch (IOException ex) {
            throw new OcrTransientException("OCR 上游连接失败：" + ex.getMessage(), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new OcrException("OCR 调用被中断", ex);
        }
        log.debug("OCR 上游响应：status={}, bytes={}, 耗时 {} ms",
                response.statusCode(),
                response.body().length,
                (System.nanoTime() - startedNanos) / 1_000_000);

        int status = response.statusCode();
        String text = new String(response.body(), StandardCharsets.UTF_8);
        if (status == 429 || status >= 500) {
            throw new OcrTransientException(
                    "OCR 上游返回 HTTP " + status + "：" + describeError(text));
        }
        if (status != 200) {
            throw new OcrException("OCR 上游返回 HTTP " + status + "：" + describeError(text));
        }

        JsonNode json;
        try {
            json = objectMapper.readTree(text);
        } catch (IOException ex) {
            throw new OcrException("OCR 上游返回的不是合法 JSON：" + snippet(text), ex);
        }
        int errorCode = json.path("errorCode").asInt(0);
        if (errorCode != 0) {
            throw new OcrException("OCR 上游错误 " + errorCode + "："
                    + json.path("errorMsg").asText("")
                    + "（logId " + json.path("logId").asText("") + "）");
        }
        return json;
    }

    private String describeError(String text) {
        try {
            JsonNode json = objectMapper.readTree(text);
            if (json.has("errorMsg") || json.has("errorCode")) {
                return json.path("errorMsg").asText("")
                        + "（errorCode " + json.path("errorCode").asInt()
                        + "，logId " + json.path("logId").asText("") + "）";
            }
        } catch (IOException ignored) {
            // 非标准错误体，退回原文
        }
        return snippet(text);
    }

    private static String snippet(String text) {
        String oneLine = text.replace('\n', ' ').replace('\r', ' ').trim();
        return oneLine.length() <= SNIPPET_LENGTH
                ? oneLine
                : oneLine.substring(0, SNIPPET_LENGTH) + "…";
    }
}
