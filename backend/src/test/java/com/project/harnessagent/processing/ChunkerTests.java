package com.project.harnessagent.processing;

import com.project.harnessagent.processing.chunk.Chunker;
import com.project.harnessagent.processing.config.WorkflowConfig.ChunkSpec;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkerTests {

    private final Chunker chunker = new Chunker();

    @Test
    void keepsShortTextAsSingleChunk() {
        ChunkSpec spec = new ChunkSpec(100, 10, "。", "\n");

        List<String> chunks = chunker.chunk("很短的一段话。", spec);

        assertThat(chunks).containsExactly("很短的一段话。");
    }

    @Test
    void splitsLongParagraphAndCarriesConfiguredOverlap() {
        ChunkSpec spec = new ChunkSpec(12, 4, "。", "\n");

        List<String> chunks = chunker.chunk("一二三四五六。七八九十甲乙。", spec);

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(1)).startsWith("四五六。");
        assertThat(chunks.get(0).length()).isLessThanOrEqualTo(12);
    }

    @Test
    void neverProducesChunkLongerThanLimitForLongUnpunctuatedText() {
        ChunkSpec spec = new ChunkSpec(7, 2, "。", "\n");
        String text = "abcdefghijklmnopqrstuvwxyz";

        List<String> chunks = chunker.chunk(text, spec);

        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.length()).isLessThanOrEqualTo(7));
    }

    @Test
    void producesIdenticalResultForIdenticalInput() {
        ChunkSpec spec = new ChunkSpec(20, 5, "。！", "\n");
        String text = "第一段内容比较长需要被切开。第二段也有内容。\n\n第三段。";

        List<String> first = chunker.chunk(text, spec);
        List<String> second = chunker.chunk(text, spec);

        assertThat(second).isEqualTo(first);
    }

    @Test
    void keepsParagraphsAsSeparateUnitsWhenTheyFit() {
        ChunkSpec spec = new ChunkSpec(100, 10, "。", "\n");

        List<String> chunks = chunker.chunk("第一段。\n第二段。", spec);

        assertThat(chunks).containsExactly("第一段。\n第二段。");
    }
}
