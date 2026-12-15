package com.project.harnessagent.parse.postprocess;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.springframework.stereotype.Component;

/**
 * 从 PDF 原生对象提取图框，作为 V3 版面结果的兜底：
 * 1. 内容流里的 re 矩形外框（矢量图表通常有）
 * 2. drawImage 的嵌入图片框
 *
 * <p>只找图框，不替代 OCR 文字/表格/公式。
 */
@Component
public class PdfFigureExtractor {

    private static final double MIN_SIDE = 100;
    private static final double SAME_BOX_TOLERANCE = 2;

    public List<int[]> extract(byte[] pdfBytes, int pageNo, int v3Width, int v3Height) {
        if (pdfBytes == null || pageNo < 1 || v3Width <= 0 || v3Height <= 0) {
            return List.of();
        }
        try (PDDocument document = PDDocument.load(pdfBytes)) {
            if (pageNo > document.getNumberOfPages()) {
                return List.of();
            }
            PDPage page = document.getPage(pageNo - 1);
            Scanner scanner = new Scanner(page);
            scanner.processPage(page);
            double pageWidth = page.getMediaBox().getWidth();
            double pageHeight = page.getMediaBox().getHeight();
            List<int[]> figures = new ArrayList<>();
            for (Rectangle2D box : dedupe(scanner.boxes)) {
                if (box.getWidth() < MIN_SIDE || box.getHeight() < MIN_SIDE) {
                    continue;
                }
                if (box.getWidth() >= pageWidth * 0.9 && box.getHeight() >= pageHeight * 0.9) {
                    continue;
                }
                figures.add(toV3(box, pageWidth, pageHeight, v3Width, v3Height));
            }
            return figures;
        } catch (IOException ex) {
            return List.of();
        }
    }

    private static List<Rectangle2D> dedupe(List<Rectangle2D> boxes) {
        List<Rectangle2D> unique = new ArrayList<>();
        for (Rectangle2D box : boxes) {
            boolean exists = unique.stream().anyMatch(other ->
                    Math.abs(other.getX() - box.getX()) < SAME_BOX_TOLERANCE
                            && Math.abs(other.getY() - box.getY()) < SAME_BOX_TOLERANCE
                            && Math.abs(other.getWidth() - box.getWidth()) < SAME_BOX_TOLERANCE
                            && Math.abs(other.getHeight() - box.getHeight()) < SAME_BOX_TOLERANCE);
            if (!exists) {
                unique.add(box);
            }
        }
        unique.sort(Comparator
                .comparingDouble((Rectangle2D box) -> -box.getY())
                .thenComparingDouble(Rectangle2D::getX));
        return unique;
    }

    private static int[] toV3(
            Rectangle2D box,
            double pageWidth,
            double pageHeight,
            int v3Width,
            int v3Height) {
        double scaleX = v3Width / pageWidth;
        double scaleY = v3Height / pageHeight;
        int x1 = clamp((int) Math.round(box.getX() * scaleX), 0, v3Width);
        int y1 = clamp(
                (int) Math.round((pageHeight - box.getY() - box.getHeight()) * scaleY),
                0,
                v3Height);
        int x2 = clamp((int) Math.round((box.getX() + box.getWidth()) * scaleX), 0, v3Width);
        int y2 = clamp((int) Math.round((pageHeight - box.getY()) * scaleY), 0, v3Height);
        return new int[] {x1, y1, x2, y2};
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(max, Math.max(min, value));
    }

    private static class Scanner extends PDFGraphicsStreamEngine {

        private final List<Rectangle2D> boxes = new ArrayList<>();

        Scanner(PDPage page) {
            super(page);
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            double minX = Math.min(Math.min(p0.getX(), p1.getX()), Math.min(p2.getX(), p3.getX()));
            double maxX = Math.max(Math.max(p0.getX(), p1.getX()), Math.max(p2.getX(), p3.getX()));
            double minY = Math.min(Math.min(p0.getY(), p1.getY()), Math.min(p2.getY(), p3.getY()));
            double maxY = Math.max(Math.max(p0.getY(), p1.getY()), Math.max(p2.getY(), p3.getY()));
            boxes.add(new Rectangle2D.Double(minX, minY, maxX - minX, maxY - minY));
        }

        @Override
        public void drawImage(PDImage pdImage) {
            var matrix = getGraphicsState().getCurrentTransformationMatrix();
            Point2D a = matrix.transformPoint(0, 0);
            Point2D b = matrix.transformPoint(1, 0);
            Point2D c = matrix.transformPoint(0, 1);
            Point2D d = matrix.transformPoint(1, 1);
            double minX = Math.min(Math.min(a.getX(), b.getX()), Math.min(c.getX(), d.getX()));
            double maxX = Math.max(Math.max(a.getX(), b.getX()), Math.max(c.getX(), d.getX()));
            double minY = Math.min(Math.min(a.getY(), b.getY()), Math.min(c.getY(), d.getY()));
            double maxY = Math.max(Math.max(a.getY(), b.getY()), Math.max(c.getY(), d.getY()));
            boxes.add(new Rectangle2D.Double(minX, minY, maxX - minX, maxY - minY));
        }

        @Override
        public void clip(int windingRule) {
        }

        @Override
        public void moveTo(float x, float y) {
        }

        @Override
        public void lineTo(float x, float y) {
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
        }

        @Override
        public Point2D getCurrentPoint() {
            return new Point2D.Double(0, 0);
        }

        @Override
        public void closePath() {
        }

        @Override
        public void endPath() {
        }

        @Override
        public void strokePath() {
        }

        @Override
        public void fillPath(int windingRule) {
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
        }

        @Override
        public void shadingFill(COSName shadingName) {
        }
    }
}
