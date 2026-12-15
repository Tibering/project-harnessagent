package com.project.harnessagent.ocr.client;

import com.project.harnessagent.ocr.config.OcrProperties;
import com.project.harnessagent.ocr.error.OcrTransientException;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class RetryingOcrClientTest {

    @Test
    void retriesTransientFailureOnce() {
        AtomicInteger calls = new AtomicInteger();
        OcrClient delegate = request -> {
            if (calls.incrementAndGet() == 1) {
                throw new OcrTransientException("timeout", null);
            }
            return new ObjectMapper().createObjectNode().put("logId", "ok");
        };
        OcrProperties properties = new OcrProperties();
        properties.setMaxRetries(1);

        JsonNode result = new RetryingOcrClient(delegate, properties)
                .infer(LayoutParsingRequest.forFile("AA==", 0));

        assertEquals(2, calls.get());
        assertEquals("ok", result.path("logId").asText());
    }
}
