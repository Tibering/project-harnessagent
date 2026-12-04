package com.project.harnessagent.processing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.harnessagent.support.PostgresTestSupport;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 端到端：发布方案 → 上传 PDF → 创建运行 → 分片可查询。 */
class ProcessingApiTests extends PostgresTestSupport {

    @TempDir
    Path temp;

    @Autowired
    MockMvc mockMvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @DynamicPropertySource
    static void disableJobs(DynamicPropertyRegistry registry) {
        registry.add("harness.processing.jobs-enabled", () -> "false");
    }

    @Test
    void textPdfIsChunkedEndToEnd() throws Exception {
        createProfile("pdf-e2e", TestProfiles.json());
        String fileId = uploadPdf("report.pdf");

        String runId = createRun("pdf-e2e", 1, fileId);
        JsonNode run = awaitTerminal(runId);

        assertThat(run.path("status").asText()).isEqualTo("succeeded");
        assertThat(run.path("items").get(0).path("chunkCount").asInt()).isPositive();

        JsonNode chunks = readJson(get("/files/" + fileId + "/chunks"));
        assertThat(chunks.path("data").path("items")).isNotEmpty();
        assertThat(chunks.path("data").path("items").get(0).path("content").asText())
                .contains("Quarterly Report");
    }

    @Test
    void rejectsFileWhoseBatchExceedsConfiguredLimit() throws Exception {
        String configuration = TestProfiles.json()
                .replace("\"batchBytes\": 104857600", "\"batchBytes\": 1");
        createProfile("pdf-tiny", configuration);
        String fileId = uploadPdf("tiny.pdf");

        mockMvc.perform(post("/processing/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(runBody("pdf-tiny", 1, fileId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNonPdfFile() throws Exception {
        String fileId = upload("notes.md", "text/markdown", "# hello".getBytes());
        createProfile("pdf-only", TestProfiles.json());

        mockMvc.perform(post("/processing/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(runBody("pdf-only", 1, fileId)))
                .andExpect(status().isBadRequest());
    }

    private void createProfile(String code, String configuration) throws Exception {
        String body = mapper.writeValueAsString(mapper.createObjectNode()
                .put("code", code)
                .put("name", code)
                .put("configuration", configuration.replace("\"code\": \"pdf-generic\"",
                        "\"code\": \"" + code + "\"")));
        mockMvc.perform(post("/processing/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    private String uploadPdf(String name) throws Exception {
        Path pdf = PdfFixtures.singleColumn(temp);
        return upload(name, "application/pdf", Files.readAllBytes(pdf));
    }

    private String upload(String name, String contentType, byte[] bytes) throws Exception {
        MockMultipartFile part = new MockMultipartFile("file", name, contentType, bytes);
        JsonNode response = readJson(mockMvc.perform(multipart("/files").file(part))
                .andExpect(status().isOk()).andReturn());
        return response.path("data").path("file").path("id").asText();
    }

    private String createRun(String code, int revision, String fileId) throws Exception {
        JsonNode response = readJson(mockMvc.perform(post("/processing/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(runBody(code, revision, fileId)))
                .andExpect(status().isOk()).andReturn());
        return response.path("data").path("id").asText();
    }

    private String runBody(String code, int revision, String fileId) throws Exception {
        return mapper.writeValueAsString(mapper.createObjectNode()
                .put("profileCode", code)
                .put("revision", revision)
                .set("fileIds", mapper.createArrayNode().add(fileId)));
    }

    private JsonNode awaitTerminal(String runId) throws Exception {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode response = readJson(mockMvc.perform(get("/processing/runs/" + runId))
                    .andExpect(status().isOk()).andReturn());
            JsonNode run = response.path("data");
            String state = run.path("status").asText();
            if (!"pending".equals(state) && !"running".equals(state)) {
                return run;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("运行未在 30s 内结束：" + runId);
    }

    private JsonNode readJson(org.springframework.test.web.servlet.RequestBuilder request)
            throws Exception {
        return readJson(mockMvc.perform(request).andReturn());
    }

    private JsonNode readJson(org.springframework.test.web.servlet.MvcResult result)
            throws Exception {
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }
}
