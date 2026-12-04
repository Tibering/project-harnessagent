package com.project.harnessagent.processing;

import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.processing.chunk.Chunker;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import com.project.harnessagent.processing.config.WorkflowConfigValidator;
import com.project.harnessagent.processing.handler.PdfStepHandler;
import com.project.harnessagent.processing.ocr.OcrCacheStore;
import com.project.harnessagent.processing.ocr.OcrClient;
import com.project.harnessagent.processing.pdf.PdfLayoutReader;
import com.project.harnessagent.processing.pdf.RegionClassifier;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** 按流程版本的步骤顺序执行处理器。 */
@Component
public class PdfPipeline {

    private final Map<String, PdfStepHandler> handlers = new LinkedHashMap<>();
    private final PdfLayoutReader layoutReader;
    private final RegionClassifier regionClassifier;
    private final Chunker chunker;
    private final OcrClient ocrClient;

    public PdfPipeline(
            List<PdfStepHandler> handlers,
            PdfLayoutReader layoutReader,
            RegionClassifier regionClassifier,
            Chunker chunker,
            OcrClient ocrClient) {
        for (PdfStepHandler handler : handlers) {
            this.handlers.put(handler.id(), handler);
        }
        this.layoutReader = layoutReader;
        this.regionClassifier = regionClassifier;
        this.chunker = chunker;
        this.ocrClient = ocrClient;
    }

    public List<String> run(
            UUID fileId,
            String tenantId,
            String contentHash,
            Path pdf,
            WorkflowConfig config,
            String renderKey,
            OcrCacheStore ocrCache,
            java.util.function.Consumer<String> onStage) {
        WorkflowConfigValidator.validate(config);
        PipelineContext context = new PipelineContext(fileId, tenantId, contentHash, pdf, config,
                layoutReader, regionClassifier, chunker, ocrClient, ocrCache, renderKey);
        for (Step step : config.steps()) {
            PdfStepHandler handler = handlers.get(step.handler());
            if (handler == null) {
                throw new BizException(ErrorCode.VALIDATION_FAILED,
                        "处理器未注册：" + step.handler());
            }
            if (onStage != null) {
                onStage.accept(step.stage());
            }
            try {
                handler.execute(context, step);
            } catch (BizException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IllegalStateException(
                        "步骤 " + step.stage() + "（" + step.handler() + "）失败："
                                + ex.getMessage(), ex);
            }
        }
        return context.chunks();
    }
}
