package com.project.harnessagent.processing;

import com.project.harnessagent.processing.chunk.Chunker;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfigParser;
import com.project.harnessagent.processing.handler.AggregateHandler;
import com.project.harnessagent.processing.handler.ChunkHandler;
import com.project.harnessagent.processing.handler.LayoutHandler;
import com.project.harnessagent.processing.handler.OcrHandler;
import com.project.harnessagent.processing.handler.PageStateHandler;
import com.project.harnessagent.processing.handler.PdfStepHandler;
import com.project.harnessagent.processing.ocr.OcrCacheStore;
import com.project.harnessagent.processing.ocr.OcrClient;
import com.project.harnessagent.processing.pdf.PdfLayoutReader;
import com.project.harnessagent.processing.pdf.RegionClassifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PipelineTests {

    @TempDir
    Path temp;

    private final WorkflowConfig config = new WorkflowConfigParser().parse(TestProfiles.json());
    private final PdfLayoutReader reader = new PdfLayoutReader();
    private final RegionClassifier classifier = new RegionClassifier();
    private final Chunker chunker = new Chunker();

    @Test
    void nativeTextPdfIsChunkedWithoutCallingOcr() throws Exception {
        StubOcr ocr = new StubOcr("# Unused\n\nUnused");
        PdfPipeline pipeline = pipeline(ocr);

        List<String> chunks = pipeline.run(fileId(), "t1", "hash", PdfFixtures.singleColumn(temp),
                config, "render", new MemoryCache(), stage -> {
                });

        assertThat(chunks).isNotEmpty();
        assertThat(ocr.calls).isZero();
        assertThat(String.join("\n", chunks)).contains("Quarterly Report");
        assertThat(String.join("\n", chunks)).doesNotContain("Company Confidential");
    }

    @Test
    void imageOnlyPdfUsesOcrAndKeepsHeadingPrefixFromProfile() throws Exception {
        StubOcr ocr = new StubOcr("# Scanned Title\n\nScanned body text from model.");
        PdfPipeline pipeline = pipeline(ocr);

        List<String> chunks = pipeline.run(fileId(), "t1", "hash", PdfFixtures.imageOnly(temp),
                config, "render", new MemoryCache(), stage -> {
                });

        assertThat(ocr.calls).isEqualTo(1);
        assertThat(String.join("\n", chunks)).contains("# Scanned Title");
        assertThat(String.join("\n", chunks)).contains("Scanned body text from model.");
    }

    @Test
    void rerunReusesOcrCacheAndProducesIdenticalChunks() throws Exception {
        StubOcr ocr = new StubOcr("# Title\n\nBody");
        PdfPipeline pipeline = pipeline(ocr);
        MemoryCache cache = new MemoryCache();
        Path pdf = PdfFixtures.imageOnly(temp);
        UUID fileId = fileId();

        List<String> first = pipeline.run(fileId, "t1", "hash", pdf, config, "render", cache,
                stage -> {
                });
        List<String> second = pipeline.run(fileId, "t1", "hash", pdf, config, "render", cache,
                stage -> {
                });

        assertThat(second).isEqualTo(first);
        assertThat(ocr.calls).isEqualTo(1);
    }

    @Test
    void ocrFailureSurfacesReadableError() throws Exception {
        OcrClient failing = (png, params) -> {
            throw new IllegalStateException("模型不可用");
        };
        PdfPipeline pipeline = pipeline(failing);

        assertThatThrownBy(() -> pipeline.run(fileId(), "t1", "hash",
                PdfFixtures.imageOnly(temp), config, "render", new MemoryCache(), stage -> {
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OCR 失败");
    }

    private PdfPipeline pipeline(OcrClient ocr) {
        List<PdfStepHandler> handlers = new ArrayList<>();
        handlers.add(new LayoutHandler());
        handlers.add(new PageStateHandler());
        handlers.add(new OcrHandler());
        handlers.add(new AggregateHandler());
        handlers.add(new ChunkHandler());
        return new PdfPipeline(handlers, reader, classifier, chunker, ocr);
    }

    private UUID fileId() {
        return UUID.randomUUID();
    }

    private static final class StubOcr implements OcrClient {

        private final String response;
        private int calls;

        private StubOcr(String response) {
            this.response = response;
        }

        @Override
        public String recognize(byte[] png, com.project.harnessagent.processing.ocr.OcrParams params) {
            calls++;
            return response;
        }
    }

    private static final class MemoryCache implements OcrCacheStore {

        private final Map<String, String> values = new HashMap<>();

        @Override
        public Optional<String> find(UUID fileId, String contentHash, int pageNo, String renderKey) {
            return Optional.ofNullable(values.get(key(fileId, pageNo, renderKey)));
        }

        @Override
        public void save(UUID fileId, String tenantId, String contentHash, int pageNo,
                String renderKey, String text) {
            values.put(key(fileId, pageNo, renderKey), text);
        }

        private String key(UUID fileId, int pageNo, String renderKey) {
            return fileId + "|" + pageNo + "|" + renderKey;
        }
    }
}
