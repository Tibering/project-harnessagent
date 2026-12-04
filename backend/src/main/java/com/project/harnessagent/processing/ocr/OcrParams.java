package com.project.harnessagent.processing.ocr;

import com.project.harnessagent.processing.config.StepParams;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;

/** OCR 调用参数；全部来自所选流程版本。 */
public record OcrParams(
        String endpoint,
        String model,
        String prompt,
        int dpi,
        int timeoutSeconds,
        double temperature,
        int maxTokens) {

    public static OcrParams from(Step step) {
        StepParams params = StepParams.of(step);
        return new OcrParams(
                params.text("endpoint"),
                params.text("model"),
                params.text("prompt"),
                params.intValue("dpi"),
                params.intValue("timeoutSeconds"),
                params.doubleValue("temperature"),
                params.intValue("maxTokens"));
    }

    /** 渲染与模型参数一起进入缓存键：任一变化都必须重新识别。 */
    public String cacheKeyMaterial() {
        return endpoint + "|" + model + "|" + prompt + "|" + dpi + "|" + temperature + "|" + maxTokens;
    }
}
