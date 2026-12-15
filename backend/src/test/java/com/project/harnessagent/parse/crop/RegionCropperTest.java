package com.project.harnessagent.parse.crop;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

class RegionCropperTest {

    @Test
    void cropsRegionFromPdfPage() throws Exception {
        byte[] pdf;
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.setNonStrokingColor(Color.RED);
                stream.addRect(100, 500, 200, 100);
                stream.fill();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            pdf = out.toByteArray();
        }

        byte[] png = new RegionCropper().crop(pdf, 1, new int[] {90, 190, 310, 310}, 612, 792);

        assertNotNull(png);
        assertTrue(png.length > 8);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(image);
        assertTrue(image.getWidth() > 0 && image.getHeight() > 0);
    }

    @Test
    void returnsNullForInvalidInput() {
        assertNull(new RegionCropper().crop(new byte[] {1}, 1, new int[] {1, 2}, 100, 100));
        assertNull(new RegionCropper().crop(null, 1, new int[] {0, 0, 1, 1}, 100, 100));
    }
}
