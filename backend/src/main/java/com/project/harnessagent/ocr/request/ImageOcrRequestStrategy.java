package com.project.harnessagent.ocr.request;

import com.project.harnessagent.ocr.client.model.LayoutParsingRequest;
import java.util.Base64;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 图片：fileType = 1。 */
@Component
public class ImageOcrRequestStrategy implements OcrRequestStrategy {

    private static final Set<String> EXTENSIONS =
            Set.of("png", "jpg", "jpeg", "tif", "tiff", "bmp");

    @Override
    public boolean supports(String ext) {
        return EXTENSIONS.contains(ext);
    }

    @Override
    public LayoutParsingRequest build(byte[] content) {
        return LayoutParsingRequest.forFile(Base64.getEncoder().encodeToString(content), 1);
    }
}
