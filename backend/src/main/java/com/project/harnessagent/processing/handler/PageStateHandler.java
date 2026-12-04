package com.project.harnessagent.processing.handler;

import com.project.harnessagent.processing.PipelineContext;
import com.project.harnessagent.processing.config.StepParams;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import org.springframework.stereotype.Component;

/** 标记文本不足、需要 OCR 的页面。阈值来自流程配置。 */
@Component
public class PageStateHandler implements PdfStepHandler {

    @Override
    public String id() {
        return "page-state";
    }

    @Override
    public void execute(PipelineContext context, Step step) {
        int threshold = StepParams.of(step).intValue("minTextCharsPerPage");
        var layout = context.layout();
        if (layout == null) {
            throw new IllegalStateException("page-state 必须在 layout 之前执行");
        }
        for (var page : layout.pages()) {
            if (page.charCount() < threshold) {
                context.ocrPages().add(page.pageNo());
            }
        }
    }
}
