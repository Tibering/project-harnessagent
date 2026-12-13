package com.project.harnessagent.ocr.client;

import com.project.harnessagent.ocr.config.OcrProperties;
import com.project.harnessagent.ocr.error.OcrException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaddleOcrClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;

    @BeforeEach
    void createServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void postsRawBase64AndPassesThroughResponse() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        server.createContext("/layout-parsing", exchange -> {
            requestBody.set(new String(
                    exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = """
                    {"logId":"l1","result":{"layoutParsingResults":[
                      {"prunedResult":{"parsing_res_list":[],"width":1,"height":1},
                       "markdown":{"text":""}}
                    ],"dataInfo":{"width":1,"height":1}},
                     "errorCode":0,"errorMsg":"Success"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        String content = "content";
        JsonNode result = client().infer(
                LayoutParsingRequest.forFile(Base64.getEncoder().encodeToString(content.getBytes()), 0));

        assertEquals("l1", result.path("logId").asText());
        assertEquals(1, result.path("result").path("layoutParsingResults").size());
        JsonNode request = objectMapper.readTree(requestBody.get());
        assertEquals(Base64.getEncoder().encodeToString(content.getBytes()),
                request.path("file").asText());
        assertEquals(0, request.path("fileType").asInt());
        assertTrue(request.path("useTableRecognition").asBoolean());
        assertTrue(request.path("useFormulaRecognition").asBoolean());
        assertTrue(request.path("visualize").isMissingNode());
    }

    @Test
    void surfacesUpstreamBusinessError() {
        server.createContext("/layout-parsing", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] response = """
                    {"logId":"l2","errorCode":422,"errorMsg":"Invalid input file"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        OcrException error = assertThrows(OcrException.class,
                () -> client().infer(LayoutParsingRequest.forFile("AA==", 1)));
        assertTrue(error.getMessage().contains("422"));
        assertTrue(error.getMessage().contains("Invalid input file"));
    }

    private PaddleOcrClient client() {
        OcrProperties properties = new OcrProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setMaxRetries(0);
        return new PaddleOcrClient(properties, objectMapper);
    }
}
