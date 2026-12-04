package com.project.harnessagent.processing.handler;

import com.project.harnessagent.processing.PipelineContext;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionType;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import com.project.harnessagent.processing.ocr.OcrParams;
import com.project.harnessagent.processing.pdf.PdfLayout.Region;
import com.project.harnessagent.processing.pdf.PdfLayout.TextLine;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

/**
 * 对文本不足的页面调用 OCR，并按 Markdown 结构（标题/表格/正文）还原区域。
 * 结果先查缓存，命中即复用，保证重跑一致。
 */
@Component
public class OcrHandler implements PdfStepHandler {

    @Override
    public String id() {
        return "ollama-ocr";
    }

    @Override
    public void execute(PipelineContext context, Step step) throws Exception {
        if (context.ocrPages().isEmpty()) {
            return;
        }
        OcrParams params = OcrParams.from(step);
        try (PDDocument document = Loader.loadPDF(context.pdf().toFile())) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int pageNo : context.ocrPages()) {
                String text = context.ocrCache()
                        .find(context.fileId(), context.contentHash(), pageNo, context.renderKey())
                        .orElseGet(() -> recognize(context, renderer, pageNo, params));
                if (text == null || text.isBlank()) {
                    throw new IllegalStateException("OCR 未返回文本：第 " + pageNo + " 页");
                }
                context.removeRegions(pageNo);
                context.addRegions(toRegions(pageNo, text));
            }
        }
    }

    private String recognize(PipelineContext context, PDFRenderer renderer, int pageNo,
            OcrParams params) {
        try {
            byte[] png = render(renderer, pageNo, params.dpi());
            String text = context.ocrClient().recognize(png, params);
            context.ocrCache().save(context.fileId(), context.tenantId(),
                    context.contentHash(), pageNo, context.renderKey(), text);
            return text;
        } catch (Exception ex) {
            throw new IllegalStateException("OCR 失败，第 " + pageNo + " 页：" + ex.getMessage(), ex);
        }
    }

    private byte[] render(PDFRenderer renderer, int pageNo, int dpi) throws IOException {
        BufferedImage image = renderer.renderImageWithDPI(pageNo - 1, dpi);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** 把 OCR 的 Markdown 文本切成区域：标题、表格、正文。 */
    private List<Region> toRegions(int pageNo, String text) {
        List<Region> regions = new ArrayList<>();
        String[] lines = text.replace("\r\n", "\n").split("\n", -1);
        int index = 0;
        int order = 0;
        while (index < lines.length) {
            String line = lines[index];
            if (line.isBlank()) {
                index++;
                continue;
            }
            RegionType type;
            List<String> block = new ArrayList<>();
            if (line.stripLeading().startsWith("#")) {
                type = RegionType.HEADING;
                block.add(line.trim().replaceFirst("^#+\\s*", ""));
                index++;
            } else if (line.stripLeading().startsWith("|")) {
                type = RegionType.TABLE;
                while (index < lines.length && lines[index].stripLeading().startsWith("|")) {
                    block.add(lines[index].trim());
                    index++;
                }
            } else {
                type = RegionType.BODY;
                while (index < lines.length && !lines[index].isBlank()
                        && !lines[index].stripLeading().startsWith("|")
                        && !lines[index].stripLeading().startsWith("#")) {
                    block.add(lines[index].trim());
                    index++;
                }
            }
            order++;
            regions.add(new Region(
                    String.format("p%04d-r%04d", pageNo, order),
                    pageNo, order, 0, type, order, order,
                    toLines(pageNo, block, order)));
        }
        return regions;
    }

    private List<TextLine> toLines(int pageNo, List<String> block, int order) {
        List<TextLine> lines = new ArrayList<>(block.size());
        double top = order;
        for (String text : block) {
            lines.add(new TextLine(pageNo, 0, top, 0, 1, 0, text, List.of()));
        }
        return lines;
    }
}
