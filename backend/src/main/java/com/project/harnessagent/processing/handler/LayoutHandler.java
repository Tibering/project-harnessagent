package com.project.harnessagent.processing.handler;

import com.project.harnessagent.processing.PipelineContext;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import com.project.harnessagent.processing.pdf.PdfLayout;
import com.project.harnessagent.processing.pdf.PdfLayout.LayoutParams;
import org.springframework.stereotype.Component;

/** 读取版面并为本机文本页建立区域；需要 OCR 的页面由 OCR 处理器补区域。 */
@Component
public class LayoutHandler implements PdfStepHandler {

    @Override
    public String id() {
        return "pdfbox-layout";
    }

    @Override
    public void execute(PipelineContext context, Step step) throws Exception {
        LayoutParams params = LayoutParams.from(step);
        PdfLayout layout = context.layoutReader().read(context.pdf(), params);
        context.setLayout(layout);
        for (PdfLayout.Page page : layout.pages()) {
            context.addRegions(context.regionClassifier().classify(page, params));
        }
    }
}
