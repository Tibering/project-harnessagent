package com.project.harnessagent.ocr.request;

import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import java.util.Base64;
import org.springframework.stereotype.Component;

/** PDF：fileType = 0。 */
@Component
public class PdfOcrRequestStrategy implements OcrRequestStrategy {

    @Override
    public boolean supports(String ext) {
        return "pdf".equals(ext);
    }

    @Override
    public LayoutParsingRequest build(byte[] content) {
        return LayoutParsingRequest.forFile(Base64.getEncoder().encodeToString(content), 0);
    }
}
