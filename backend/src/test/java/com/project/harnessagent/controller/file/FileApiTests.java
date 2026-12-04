package com.project.harnessagent.controller.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.storage.FileStorage;
import com.project.harnessagent.support.IdentityTestSupport;
import com.project.harnessagent.support.InMemoryFileStorage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

class FileApiTests extends IdentityTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private FileMapper fileMapper;

    @Autowired
    private FileStorage fileStorage;

    @AfterEach
    void cleanDatabase() {
        jdbc.execute("delete from file_chunk");
        jdbc.execute("delete from ingest_task");
        jdbc.execute("delete from file");
    }

    @Test
    void uploadListDetailDeleteRestorePurge() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        byte[] content = "hello 文件".getBytes(StandardCharsets.UTF_8);

        JsonNode uploaded = upload(identity, "notes.txt", content, 200);
        String id = uploaded.path("data").path("file").path("id").asText();
        assertFalse(uploaded.path("data").path("deduplicated").asBoolean());
        assertEquals("pending", uploaded.path("data").path("file").path("status").asText());
        assertEquals("txt", uploaded.path("data").path("file").path("type").asText());
        assertEquals(content.length, uploaded.path("data").path("file").path("sizeBytes").asInt());

        mvc.perform(withIdentity(get("/files").param("view", "active").param("size", "50"), identity))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("notes.txt"))
                .andExpect(jsonPath("$.data.items[0].chunkCount").value(0));

        JsonNode duplicate = upload(identity, "notes.txt", content, 200);
        assertTrue(duplicate.path("data").path("deduplicated").asBoolean());
        assertEquals(id, duplicate.path("data").path("file").path("id").asText());

        mvc.perform(withIdentity(get("/files/" + id), identity))
                .andExpect(jsonPath("$.data.name").value("notes.txt"));

        mvc.perform(withIdentity(get("/files/" + id + "/chunks"), identity))
                .andExpect(jsonPath("$.data.total").value(0));

        mvc.perform(withIdentity(delete("/files/" + id), identity))
                .andExpect(jsonPath("$.data.deletedAt").isNotEmpty());

        mvc.perform(withIdentity(get("/files").param("view", "trash"), identity))
                .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(withIdentity(get("/files").param("view", "active"), identity))
                .andExpect(jsonPath("$.data.total").value(0));

        mvc.perform(withIdentity(post("/files/" + id + "/restore"), identity))
                .andExpect(jsonPath("$.data.deletedAt").doesNotExist());

        mvc.perform(withIdentity(delete("/files/" + id), identity)).andReturn();
        mvc.perform(withIdentity(post("/files/" + id + "/purge"), identity))
                .andExpect(jsonPath("$.code").value(0));

        mvc.perform(withIdentity(get("/files/" + id), identity))
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    void rejectUnsupportedExtension() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        JsonNode result = upload(identity, "tool.exe", "binary".getBytes(StandardCharsets.UTF_8), 400);
        assertEquals(40002, result.path("code").asInt());
    }

    @Test
    void rejectSpoofedMime() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        JsonNode result = upload(identity, "fake.pdf", "not a pdf".getBytes(StandardCharsets.UTF_8), 400);
        assertEquals(40002, result.path("code").asInt());
    }

    @Test
    void duplicateUploadResetsFailedFileToPending() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        byte[] content = "retry me".getBytes(StandardCharsets.UTF_8);
        String hash = sha256(content);

        FileEntity failed = new FileEntity();
        failed.setId(UUID.randomUUID());
        failed.setTenantId("default");
        failed.setName("broken.txt");
        failed.setExt("txt");
        failed.setMime("text/plain");
        failed.setSizeBytes(content.length);
        failed.setContentHash(hash);
        failed.setStorageKey("default/202611/" + hash + ".txt");
        failed.setStatus("failed");
        failed.setActiveChunkGeneration(0);
        failed.setUploaderName("旧用户");
        failed.setLastOperatorName("旧用户");
        failed.setLastOperatedAt(OffsetDateTime.now());
        failed.setChunkSpecVersion("para500-overlap50-punct-v1");
        failed.setParserVersion("tika-2.9.2/pdfbox-2.0.31");
        failed.setCreatedAt(OffsetDateTime.now());
        failed.setUpdatedAt(OffsetDateTime.now());
        failed.setFailureReason("解析失败");
        fileMapper.insert(failed);

        JsonNode result = upload(identity, "broken.txt", content, 200);
        assertTrue(result.path("data").path("deduplicated").asBoolean());
        assertEquals(failed.getId().toString(), result.path("data").path("file").path("id").asText());
        assertEquals("pending", result.path("data").path("file").path("status").asText());
        assertTrue(result.path("data").path("file").path("failureReason").isMissingNode()
                || result.path("data").path("file").path("failureReason").isNull());
    }

    @Test
    void purgeKeepsObjectSharedWithLiveDuplicate() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        byte[] content = "shared object".getBytes(StandardCharsets.UTF_8);

        String firstId = upload(identity, "shared.txt", content, 200)
                .path("data").path("file").path("id").asText();
        String storageKey = jdbc.queryForObject(
                "select storage_key from file where id = ?::uuid", String.class, firstId);

        mvc.perform(withIdentity(delete("/files/" + firstId), identity)).andReturn();
        String secondId = upload(identity, "shared.txt", content, 200)
                .path("data").path("file").path("id").asText();
        assertFalse(firstId.equals(secondId));

        mvc.perform(withIdentity(post("/files/" + firstId + "/purge"), identity))
                .andExpect(jsonPath("$.code").value(0));

        InMemoryFileStorage memory = (InMemoryFileStorage) fileStorage;
        assertNotNull(memory.get(storageKey), "共享对象不能被旧记录的清理删掉");

        mvc.perform(withIdentity(get("/files/" + secondId), identity))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void markdownExportsLatestGenerationInChunkOrderWithUtf8Filename() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        FileEntity file = insertFile("报告 \"测试\".pdf");
        insertChunk(file, 1, 1, "old generation must not appear");
        insertChunk(file, 2, 2, "second latest chunk");
        insertChunk(file, 2, 1, "first latest chunk");

        MvcResult result = mvc.perform(withIdentity(
                        get("/files/" + file.getId() + "/markdown"), identity))
                .andReturn();

        assertEquals(200, result.getResponse().getStatus());
        MediaType contentType = MediaType.parseMediaType(result.getResponse().getContentType());
        assertTrue(contentType.isCompatibleWith(MediaType.parseMediaType("text/markdown")));
        assertEquals(StandardCharsets.UTF_8, contentType.getCharset());
        assertEquals("first latest chunk\n\nsecond latest chunk",
                result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        ContentDisposition disposition = ContentDisposition.parse(
                result.getResponse().getHeader("Content-Disposition"));
        assertEquals("报告 \"测试\".md", disposition.getFilename());
    }

    @Test
    void markdownExportRejectsFileWithoutChunks() throws Exception {
        JsonNode identity = enter("file-" + shortId(), "文件用户");
        FileEntity file = insertFile("empty.pdf");

        MvcResult result = mvc.perform(withIdentity(
                        get("/files/" + file.getId() + "/markdown"), identity))
                .andReturn();

        assertEquals(409, result.getResponse().getStatus());
        assertEquals(40901, readJson(result).path("code").asInt());
    }

    private FileEntity insertFile(String name) throws Exception {
        String hash = sha256(UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        OffsetDateTime now = OffsetDateTime.now();
        FileEntity file = new FileEntity();
        file.setId(UUID.randomUUID());
        file.setTenantId("default");
        file.setName(name);
        file.setExt("pdf");
        file.setMime("application/pdf");
        file.setSizeBytes(1);
        file.setContentHash(hash);
        file.setStorageKey("default/202612/" + hash + ".pdf");
        file.setStatus("chunked");
        file.setActiveChunkGeneration(0);
        file.setUploaderName("测试用户");
        file.setLastOperatorName("测试用户");
        file.setLastOperatedAt(now);
        file.setChunkSpecVersion("test-chunk");
        file.setParserVersion("test-parser");
        file.setCreatedAt(now);
        file.setUpdatedAt(now);
        fileMapper.insert(file);
        return file;
    }

    private void insertChunk(FileEntity file, int generation, int index, String content) {
        jdbc.update("""
                INSERT INTO file_chunk
                    (id, file_id, tenant_id, generation, chunk_index, content, char_count)
                VALUES (?::uuid, ?::uuid, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID().toString(), file.getId().toString(), file.getTenantId(),
                generation, index, content, content.length());
    }

    private JsonNode upload(JsonNode identity, String name, byte[] content, int expectedStatus)
            throws Exception {
        return upload(identity, name, content, "text/plain", expectedStatus);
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

    private static String sha256(byte[] content) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(content));
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
