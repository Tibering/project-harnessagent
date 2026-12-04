package com.project.harnessagent.processing.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * 小米 OCR（本机 Ollama）客户端：POST {endpoint}/api/chat，取 message.content。
 * 不做任何参数兜底，超时、模型、提示词都由流程版本给出。
 */
@Component
public class OllamaOcrClient implements OcrClient {

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Override
    public String recognize(byte[] png, OcrParams params) throws Exception {
        String base = params.endpoint().endsWith("/")
                ? params.endpoint().substring(0, params.endpoint().length() - 1)
                : params.endpoint();
        ObjectNode body = mapper.createObjectNode();
        body.put("model", params.model());
        body.put("stream", false);
        ObjectNode options = body.putObject("options");
        options.put("temperature", params.temperature());
        options.put("num_predict", params.maxTokens());
        ArrayNode messages = body.putArray("messages");
        ObjectNode message = messages.addObject();
        message.put("role", "user");
        message.put("content", params.prompt());
        message.putArray("images").add(Base64.getEncoder().encodeToString(png));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(base + "/api/chat"))
                .timeout(Duration.ofSeconds(params.timeoutSeconds()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("OCR 服务返回 " + response.statusCode()
                    + "：" + abbreviate(response.body()));
        }
        JsonNode root = mapper.readTree(response.body());
        JsonNode content = root.path("message").path("content");
        if (content.isMissingNode() || content.isNull()) {
            throw new IllegalStateException("OCR 响应缺少 message.content：" + abbreviate(response.body()));
        }
        return content.asText();
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 300 ? text : text.substring(0, 300) + "…";
    }
}
