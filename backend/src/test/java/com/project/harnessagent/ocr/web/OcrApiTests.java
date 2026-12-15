package com.project.harnessagent.ocr.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.harnessagent.support.IdentityTestSupport;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

class OcrApiTests extends IdentityTestSupport {

    private static final AtomicReference<String> LAST_REQUEST = new AtomicReference<>();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final HttpServer OCR_UPSTREAM = startFakeUpstream();

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void ocrProperties(DynamicPropertyRegistry registry) {
        registry.add("harness.ocr.base-url",
                () -> "http://127.0.0.1:" + OCR_UPSTREAM.getAddress().getPort());
        registry.add("harness.ocr.max-concurrency", () -> "1");
        registry.add("harness.ocr.queue-capacity", () -> "2");
    }

    @AfterEach
    void cleanDatabase() {
        jdbc.execute("delete from document_parse_result");
        jdbc.execute("delete from file_chunk");
        jdbc.execute("delete from ingest_task");
        jdbc.execute("delete from file");
    }

    @Test
    void submitsPdfAndPollsUntilSucceeded() throws Exception {
        JsonNode identity = enter("ocr-" + shortId(), "OCR 用户");
        byte[] pdf = samplePdf();
        String fileId = upload(identity, "scan.pdf", pdf, "application/pdf", 200)
                .path("data").path("file").path("id").asText();

        MvcResult submitted = mvc.perform(
                        withIdentity(post("/ocr/files/" + fileId), identity))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode data = readJson(submitted).path("data");
        String jobId = data.path("jobId").asText();
        assertFalse(jobId.isBlank());

        JsonNode job = null;
        for (int i = 0; i < 100; i++) {
            job = readJson(mvc.perform(withIdentity(get("/ocr/jobs/" + jobId), identity))
                    .andReturn()).path("data");
            String status = job.path("status").asText();
            if ("succeeded".equals(status) || "failed".equals(status)) {
                break;
            }
            Thread.sleep(50);
        }

        assertNotNull(job);
        assertEquals("succeeded", job.path("status").asText());
        String resultId = job.path("resultId").asText();
        assertFalse(resultId.isBlank());
        assertEquals("fake-log", job.path("result").path("logId").asText());
        assertEquals("fake text", job.path("result").path("result")
                .path("layoutParsingResults").get(0)
                .path("prunedResult").path("parsing_res_list").get(0)
                .path("block_content").asText());

        mvc.perform(withIdentity(get("/parse/results"), identity))
                .andExpect(jsonPath("$.data[0].id").value(resultId))
                .andExpect(jsonPath("$.data[0].fileName").value("scan.pdf"))
                .andExpect(jsonPath("$.data[0].pageCount").value(1));
        mvc.perform(withIdentity(get("/parse/results/" + resultId), identity))
                .andExpect(jsonPath("$.data.result.blockCount").value(1));
        mvc.perform(withIdentity(get("/parse/results/" + resultId + "/pages/1"), identity))
                .andExpect(jsonPath("$.data.prunedResult.parsing_res_list[0].block_content")
                        .value("fake text"));

        JsonNode upstreamRequest = MAPPER.readTree(LAST_REQUEST.get());
        assertEquals(0, upstreamRequest.path("fileType").asInt());
        assertTrue(Base64.getDecoder().decode(upstreamRequest.path("file").asText()).length > 0);
        assertFalse(upstreamRequest.path("file").asText().startsWith("data:"));
    }

    @Test
    void rejectsNonPdfFile() throws Exception {
        JsonNode identity = enter("ocr-txt-" + shortId(), "OCR 用户");
        String fileId = upload(identity, "plain.txt",
                "hello".getBytes(StandardCharsets.UTF_8), "text/plain", 200)
                .path("data").path("file").path("id").asText();

        mvc.perform(withIdentity(post("/ocr/files/" + fileId), identity))
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    void unknownJobReturnsNotFound() throws Exception {
        JsonNode identity = enter("ocr-job-" + shortId(), "OCR 用户");
        mvc.perform(withIdentity(get("/ocr/jobs/" + UUID.randomUUID()), identity))
                .andExpect(jsonPath("$.code").value(40401));
    }

    private JsonNode upload(
            JsonNode identity, String name, byte[] content, String contentType, int expectedStatus)
            throws Exception {
        MockMultipartFile multipartFile =
                new MockMultipartFile("file", name, contentType, content);
        MvcResult result = mvc.perform(withIdentity(multipart("/files").file(multipartFile), identity))
                .andReturn();
        assertEquals(expectedStatus, result.getResponse().getStatus());
        return readJson(result);
    }

    private static HttpServer startFakeUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/layout-parsing", exchange -> {
                LAST_REQUEST.set(new String(
                        exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] response = """
                        {"logId":"fake-log","result":{"layoutParsingResults":[
                          {"prunedResult":{"parsing_res_list":[
                            {"block_label":"text","block_content":"fake text","block_bbox":[0,0,10,10]}
                          ],"width":10,"height":20},"markdown":{"text":"fake text"}}
                        ],"dataInfo":{"type":"image","width":10,"height":20}},
                        "errorCode":0,"errorMsg":"Success"}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException("启动假 OCR 服务失败", ex);
        }
    }

    private static byte[] samplePdf() {
        String pdf = """
                %PDF-1.4
                1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj
                2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj
                3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 300]>>endobj
                trailer<</Root 1 0 R>>
                %%EOF
                """;
        return pdf.getBytes(StandardCharsets.US_ASCII);
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
