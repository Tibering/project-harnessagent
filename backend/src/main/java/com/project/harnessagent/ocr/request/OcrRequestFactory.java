package com.project.harnessagent.ocr.request;

import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import java.util.List;
import org.springframework.stereotype.Component;

/** 工厂（Factory）：从策略列表里挑一个，避免业务代码写 if/else。 */
@Component
public class OcrRequestFactory {

    private final List<OcrRequestStrategy> strategies;

    public OcrRequestFactory(List<OcrRequestStrategy> strategies) {
        this.strategies = List.copyOf(strategies);
    }

    public LayoutParsingRequest create(String ext, byte[] content) {
        return strategies.stream()
                .filter(strategy -> strategy.supports(ext))
                .findFirst()
                .orElseThrow(() -> new BizException(
                        ErrorCode.FILE_TYPE_UNSUPPORTED, "不支持的 OCR 文件类型：" + ext))
                .build(content);
    }
}
