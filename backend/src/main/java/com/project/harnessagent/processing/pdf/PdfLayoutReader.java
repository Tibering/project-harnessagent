package com.project.harnessagent.processing.pdf;

import com.project.harnessagent.processing.pdf.PdfLayout.Page;
import com.project.harnessagent.processing.pdf.PdfLayout.TextLine;
import com.project.harnessagent.processing.pdf.PdfLayout.Word;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

/**
 * 用 PDFBox 抽取每页文本行的坐标与字号；纯图片页会得到空行列表，交由后续 OCR 步骤处理。
 */
@Component
public class PdfLayoutReader {

    public PdfLayout read(Path pdf, PdfLayout.LayoutParams params) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            CollectingStripper stripper = new CollectingStripper();
            stripper.setSortByPosition(true);
            stripper.setStartPage(1);
            stripper.setEndPage(document.getNumberOfPages());
            stripper.getText(document);

            Map<Integer, List<TextLine>> byPage = new TreeMap<>();
            for (TextLine line : stripper.lines) {
                byPage.computeIfAbsent(line.pageNo(), key -> new ArrayList<>()).add(line);
            }

            List<Page> pages = new ArrayList<>();
            for (int i = 0; i < document.getNumberOfPages(); i++) {
                int pageNo = i + 1;
                PDPage page = document.getPage(i);
                double width = page.getMediaBox().getWidth();
                double height = page.getMediaBox().getHeight();
                List<TextLine> lines = byPage.getOrDefault(pageNo, List.of());
                pages.add(new Page(pageNo, width, height,
                        mergeSameLine(lines, params.lineToleranceRatio())));
            }
            return new PdfLayout(pages);
        }
    }

    /** 同一视觉行被拆成多次 writeString 时合并，避免产生伪区域。 */
    private List<TextLine> mergeSameLine(List<TextLine> lines, double tolerance) {
        if (lines.isEmpty()) {
            return List.of();
        }
        List<TextLine> sorted = new ArrayList<>(lines);
        sorted.sort(Comparator.comparingDouble(TextLine::top).thenComparingDouble(TextLine::minX));
        List<TextLine> merged = new ArrayList<>();
        for (TextLine line : sorted) {
            if (merged.isEmpty()) {
                merged.add(line);
                continue;
            }
            TextLine last = merged.get(merged.size() - 1);
            double lastCenter = last.top() + last.height() / 2;
            double currentCenter = line.top() + line.height() / 2;
            double limit = tolerance * Math.max(last.height(), line.height());
            if (Math.abs(lastCenter - currentCenter) <= limit) {
                merged.set(merged.size() - 1, join(last, line));
            } else {
                merged.add(line);
            }
        }
        return merged;
    }

    private TextLine join(TextLine left, TextLine right) {
        double minX = Math.min(left.minX(), right.minX());
        double maxX = Math.max(left.maxX(), right.maxX());
        List<TextLine> parts = left.minX() <= right.minX()
                ? List.of(left, right)
                : List.of(right, left);
        List<Word> words = new ArrayList<>(left.words());
        words.addAll(right.words());
        words.sort(Comparator.comparingDouble(Word::x));
        String text = parts.get(0).text() + " " + parts.get(1).text();
        return new TextLine(left.pageNo(), minX, Math.min(left.top(), right.top()),
                maxX - minX, Math.max(left.height(), right.height()),
                Math.max(left.fontSize(), right.fontSize()), text, words);
    }

    private static final class CollectingStripper extends PDFTextStripper {

        private final List<TextLine> lines = new ArrayList<>();

        private CollectingStripper() throws IOException {
            super();
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            if (text == null || text.isBlank() || positions.isEmpty()) {
                return;
            }
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double top = Double.MAX_VALUE;
            double bottom = -Double.MAX_VALUE;
            double fontSize = 0;
            List<Word> words = new ArrayList<>();
            for (TextPosition position : positions) {
                if (position.getUnicode() != null && !position.getUnicode().isBlank()) {
                    minX = Math.min(minX, position.getXDirAdj());
                    maxX = Math.max(maxX, position.getXDirAdj() + position.getWidthDirAdj());
                    top = Math.min(top, position.getYDirAdj() - position.getHeightDir());
                    bottom = Math.max(bottom, position.getYDirAdj());
                    fontSize = Math.max(fontSize, position.getFontSizeInPt());
                    words.add(new Word(position.getXDirAdj(), position.getWidthDirAdj()));
                }
            }
            if (words.isEmpty()) {
                return;
            }
            lines.add(new TextLine(getCurrentPageNo(), minX, top, maxX - minX,
                    Math.max(bottom - top, 1), fontSize, text.trim(), words));
        }
    }
}
