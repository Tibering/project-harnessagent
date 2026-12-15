package com.project.harnessagent.parse.crop;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 按 V3 的 block_bbox 从 PDF 页面裁剪区域图，供人工核对表格/公式/图片。
 * bbox 使用 V3 的页面坐标系，按 prunedResult.width/height 换算到渲染图。
 */
@Component
public class RegionCropper {

    private static final Logger log = LoggerFactory.getLogger(RegionCropper.class);
    private static final float DPI = 200f;

    public byte[] crop(
            byte[] pdfBytes, int pageNo, int[] bbox, int sourceWidth, int sourceHeight) {
        if (pdfBytes == null
                || bbox == null
                || bbox.length < 4
                || sourceWidth <= 0
                || sourceHeight <= 0) {
            return null;
        }
        try (PDDocument document = PDDocument.load(pdfBytes)) {
            if (pageNo < 1 || pageNo > document.getNumberOfPages()) {
                return null;
            }
            BufferedImage page = new PDFRenderer(document)
                    .renderImageWithDPI(pageNo - 1, DPI, ImageType.RGB);
            double scaleX = page.getWidth() / (double) sourceWidth;
            double scaleY = page.getHeight() / (double) sourceHeight;
            int x1 = clamp((int) Math.floor(bbox[0] * scaleX), 0, page.getWidth() - 1);
            int y1 = clamp((int) Math.floor(bbox[1] * scaleY), 0, page.getHeight() - 1);
            int x2 = clamp((int) Math.ceil(bbox[2] * scaleX), x1 + 1, page.getWidth());
            int y2 = clamp((int) Math.ceil(bbox[3] * scaleY), y1 + 1, page.getHeight());
            BufferedImage cropped = page.getSubimage(x1, y1, x2 - x1, y2 - y1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(cropped, "png", out);
            return out.toByteArray();
        } catch (Exception ex) {
            log.warn("裁剪区域失败：page={}, bbox={}", pageNo, java.util.Arrays.toString(bbox), ex);
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(max, Math.max(min, value));
    }
}
