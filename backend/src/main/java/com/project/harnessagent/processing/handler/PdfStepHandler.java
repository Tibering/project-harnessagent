package com.project.harnessagent.processing.handler;

import com.project.harnessagent.processing.PipelineContext;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;

/** 流程步骤处理器：id 必须出现在 HandlerCatalog 中。 */
public interface PdfStepHandler {

    String id();

    void execute(PipelineContext context, Step step) throws Exception;
}
