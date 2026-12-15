package com.project.harnessagent.parse.postprocess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

class PdfFigureExtractorTest {

    @Test
    void extractsLargeVectorFrames() throws Exception {
        byte[] pdf = sixChartPdf();

        List<int[]> figures = new PdfFigureExtractor().extract(pdf, 1, 612, 792);

        assertEquals(6, figures.size());
        for (int[] box : figures) {
            assertTrue(box[2] > box[0]);
            assertTrue(box[3] > box[1]);
        }
    }

    private static byte[] sixChartPdf() throws Exception {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                for (int row = 0; row < 3; row++) {
                    for (int col = 0; col < 2; col++) {
                        stream.addRect(50 + col * 260, 500 - row * 200, 200, 150);
                        stream.stroke();
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
