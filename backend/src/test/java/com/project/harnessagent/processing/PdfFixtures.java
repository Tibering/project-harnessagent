package com.project.harnessagent.processing;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/** 测试用 PDF 由代码生成，不依赖仓库里的具体文件。 */
public final class PdfFixtures {

    public static Path singleColumn(Path dir) throws Exception {
        Path file = dir.resolve("single-column.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                write(content, 20, 50, 780, "Quarterly Report");
                write(content, 11, 50, 740, "This is the first body paragraph of the report.");
                write(content, 11, 50, 724, "It continues with a second line of ordinary text.");
                write(content, 11, 50, 708, "And a third line that describes the findings.");
                write(content, 8, 50, 820, "Company Confidential 2026");
                write(content, 8, 50, 25, "Page 1 of 1");
            }
            document.save(file.toFile());
        }
        return file;
    }

    public static Path twoColumn(Path dir) throws Exception {
        Path file = dir.resolve("two-column.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (int i = 0; i < 5; i++) {
                    write(content, 11, 50, 740 - i * 16, "Left column line " + (i + 1));
                }
                for (int i = 0; i < 5; i++) {
                    write(content, 11, 330, 740 - i * 16, "Right column line " + (i + 1));
                }
            }
            document.save(file.toFile());
        }
        return file;
    }

    public static Path imageOnly(Path dir) throws Exception {
        Path file = dir.resolve("image-only.pdf");
        BufferedImage image = new BufferedImage(400, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 400, 600);
        graphics.setColor(Color.BLACK);
        graphics.fillRect(40, 60, 320, 20);
        graphics.drawRect(40, 120, 320, 200);
        graphics.dispose();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.drawImage(pdImage, 50, 50, 495, 742);
            }
            document.save(file.toFile());
        }
        return file;
    }

    public static Path broken(Path dir) throws Exception {
        Path file = dir.resolve("broken.pdf");
        java.nio.file.Files.writeString(file, "this is not a pdf");
        return file;
    }

    private static void write(PDPageContentStream content, float size, float x, float y,
            String text) throws Exception {
        PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        content.beginText();
        content.setFont(font, size);
        content.newLineAtOffset(x, y);
        content.showText(text);
        content.endText();
    }

    private PdfFixtures() {
    }
}
