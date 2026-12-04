package com.project.harnessagent.processing.handler;

import com.project.harnessagent.processing.PipelineContext;
import com.project.harnessagent.processing.PipelineContext.Block;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** 逐个区域切分，分片不跨区域，避免表格/公式被正文规则切碎。 */
@Component
public class ChunkHandler implements PdfStepHandler {

    @Override
    public String id() {
        return "paragraph-chunker";
    }

    @Override
    public void execute(PipelineContext context, Step step) {
        List<String> chunks = new ArrayList<>();
        for (Block block : context.blocks()) {
            chunks.addAll(context.chunker().chunk(block.text(), context.config().chunk()));
        }
        context.setChunks(chunks);
    }
}
