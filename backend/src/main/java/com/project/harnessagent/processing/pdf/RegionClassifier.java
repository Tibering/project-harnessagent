package com.project.harnessagent.processing.pdf;

import com.project.harnessagent.processing.config.WorkflowConfig.RegionType;
import com.project.harnessagent.processing.pdf.PdfLayout.LayoutParams;
import com.project.harnessagent.processing.pdf.PdfLayout.Page;
import com.project.harnessagent.processing.pdf.PdfLayout.Region;
import com.project.harnessagent.processing.pdf.PdfLayout.TextLine;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 版面分区与分类：先按最大横向空白切栏，再按竖直间距聚成区域，
 * 最后用字号、位置带、列间隙与公式符号比例判定类型。
 */
@Component
public class RegionClassifier {

    private static final String FORMULA_SYMBOLS = "=+−×÷∑∫√∞≈≠≤≥±∂^∑∏";

    public List<Region> classify(Page page, LayoutParams params) {
        List<List<TextLine>> columns = new ArrayList<>();
        splitColumns(page.lines(), page.width(), params, 0, columns);
        columns.sort(Comparator.comparingDouble(column -> column.stream()
                .mapToDouble(TextLine::minX).min().orElse(0)));

        double medianFont = medianFont(page.lines());
        List<Region> regions = new ArrayList<>();
        int order = 0;
        for (List<TextLine> column : columns) {
            for (List<TextLine> block : cluster(column, params)) {
                RegionType type = classifyType(page, block, params, medianFont);
                double top = block.stream().mapToDouble(TextLine::top).min().orElse(0);
                double bottom = block.stream().mapToDouble(TextLine::bottom).max().orElse(top);
                order++;
                regions.add(new Region(
                        String.format("p%04d-r%04d", page.pageNo(), order),
                        page.pageNo(), order, columns.indexOf(column), type, top, bottom, block));
            }
        }
        return regions;
    }

    private void splitColumns(List<TextLine> lines, double pageWidth, LayoutParams params,
            int depth, List<List<TextLine>> out) {
        if (lines.size() < 2 * params.columnMinLines() || depth >= 3) {
            out.add(lines);
            return;
        }
        double gapStart = -1;
        double gapSize = 0;
        List<TextLine> sorted = lines.stream()
                .sorted(Comparator.comparingDouble(TextLine::minX))
                .toList();
        double runningMaxX = sorted.get(0).maxX();
        for (int i = 1; i < sorted.size(); i++) {
            TextLine line = sorted.get(i);
            double gap = line.minX() - runningMaxX;
            if (gap > gapSize) {
                gapSize = gap;
                gapStart = runningMaxX + gap / 2;
            }
            runningMaxX = Math.max(runningMaxX, line.maxX());
        }
        if (gapStart < 0 || gapSize < params.columnGapRatio() * pageWidth) {
            out.add(lines);
            return;
        }
        List<TextLine> left = new ArrayList<>();
        List<TextLine> right = new ArrayList<>();
        for (TextLine line : lines) {
            if (line.centerX() < gapStart) {
                left.add(line);
            } else {
                right.add(line);
            }
        }
        if (left.size() < params.columnMinLines() || right.size() < params.columnMinLines()) {
            out.add(lines);
            return;
        }
        splitColumns(left, pageWidth, params, depth + 1, out);
        splitColumns(right, pageWidth, params, depth + 1, out);
    }

    private List<List<TextLine>> cluster(List<TextLine> column, LayoutParams params) {
        List<List<TextLine>> blocks = new ArrayList<>();
        List<TextLine> sorted = column.stream()
                .sorted(Comparator.comparingDouble(TextLine::top))
                .toList();
        List<TextLine> current = new ArrayList<>();
        for (TextLine line : sorted) {
            if (current.isEmpty()) {
                current.add(line);
                continue;
            }
            TextLine previous = current.get(current.size() - 1);
            double gap = line.top() - previous.bottom();
            double limit = params.lineGapFactor() * Math.max(1, previous.height());
            double overlap = horizontalOverlap(current, line);
            if (gap > limit || overlap < params.horizontalOverlapRatio()) {
                blocks.add(List.copyOf(current));
                current.clear();
            }
            current.add(line);
        }
        if (!current.isEmpty()) {
            blocks.add(List.copyOf(current));
        }
        return blocks;
    }

    private double horizontalOverlap(List<TextLine> block, TextLine line) {
        double minX = block.stream().mapToDouble(TextLine::minX).min().orElse(line.minX());
        double maxX = block.stream().mapToDouble(TextLine::maxX).max().orElse(line.maxX());
        double overlap = Math.min(maxX, line.maxX()) - Math.max(minX, line.minX());
        double denominator = Math.min(maxX - minX, Math.max(1, line.width()));
        return overlap <= 0 ? 0 : overlap / Math.max(1, denominator);
    }

    private RegionType classifyType(Page page, List<TextLine> block, LayoutParams params,
            double medianFont) {
        double top = block.stream().mapToDouble(TextLine::top).min().orElse(0);
        double bottom = block.stream().mapToDouble(TextLine::bottom).max().orElse(top);
        double maxFont = block.stream().mapToDouble(TextLine::fontSize).max().orElse(0);
        boolean headingSized = medianFont > 0 && maxFont >= medianFont * params.headingScale();
        // 页眉页脚只在「小字号单行」时才判定，避免把靠近页顶的大标题当成页眉。
        if (block.size() == 1 && !headingSized
                && top < params.headerBandRatio() * page.height()) {
            return RegionType.HEADER;
        }
        if (block.size() == 1 && !headingSized
                && bottom > (1 - params.footerBandRatio()) * page.height()) {
            return RegionType.FOOTER;
        }
        if (block.size() <= params.headingMaxLines() && headingSized) {
            return RegionType.HEADING;
        }
        if (looksLikeTable(block, page.width(), params)) {
            return RegionType.TABLE;
        }
        if (formulaRatio(block) >= params.formulaSymbolRatio()) {
            return RegionType.FORMULA;
        }
        return RegionType.BODY;
    }

    private boolean looksLikeTable(List<TextLine> block, double pageWidth, LayoutParams params) {
        int tabularLines = 0;
        for (TextLine line : block) {
            int gaps = 0;
            List<PdfLayout.Word> words = line.words().stream()
                    .sorted(Comparator.comparingDouble(PdfLayout.Word::x))
                    .toList();
            double previousEnd = Double.NaN;
            for (PdfLayout.Word word : words) {
                if (!Double.isNaN(previousEnd)
                        && word.x() - previousEnd > params.tableColumnGapRatio() * pageWidth) {
                    gaps++;
                }
                previousEnd = word.x() + word.width();
            }
            if (gaps >= 2) {
                tabularLines++;
            }
        }
        return tabularLines >= params.tableMinRows()
                && tabularLines >= Math.max(1, block.size() / 2);
    }

    private double formulaRatio(List<TextLine> block) {
        int symbols = 0;
        int total = 0;
        for (TextLine line : block) {
            for (int i = 0; i < line.text().length(); i++) {
                char ch = line.text().charAt(i);
                if (Character.isWhitespace(ch)) {
                    continue;
                }
                total++;
                if (FORMULA_SYMBOLS.indexOf(ch) >= 0) {
                    symbols++;
                }
            }
        }
        return total == 0 ? 0 : (double) symbols / total;
    }

    private double medianFont(List<TextLine> lines) {
        if (lines.isEmpty()) {
            return 0;
        }
        List<Double> fonts = lines.stream().map(TextLine::fontSize).sorted().toList();
        return fonts.get(fonts.size() / 2);
    }
}
