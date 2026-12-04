package com.project.harnessagent.processing.pdf;

import com.project.harnessagent.processing.config.StepParams;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionType;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import java.util.List;

/** PDF 版面中间模型：页面、文本行、区域。坐标单位为 PDF 点，y 向下。 */
public final class PdfLayout {

    private final List<Page> pages;

    public PdfLayout(List<Page> pages) {
        this.pages = List.copyOf(pages);
    }

    public List<Page> pages() {
        return pages;
    }

    public int pageCount() {
        return pages.size();
    }

    public Page page(int pageNo) {
        if (pageNo < 1 || pageNo > pages.size()) {
            throw new IllegalArgumentException("页码超出范围：" + pageNo);
        }
        return pages.get(pageNo - 1);
    }

    public record Word(double x, double width) {
    }

    public record TextLine(
            int pageNo,
            double minX,
            double top,
            double width,
            double height,
            double fontSize,
            String text,
            List<Word> words) {

        public double maxX() {
            return minX + width;
        }

        public double bottom() {
            return top + height;
        }

        public double centerX() {
            return minX + width / 2;
        }
    }

    public record Page(int pageNo, double width, double height, List<TextLine> lines) {

        public String text() {
            StringBuilder builder = new StringBuilder();
            for (TextLine line : lines) {
                if (!builder.isEmpty()) {
                    builder.append('\n');
                }
                builder.append(line.text());
            }
            return builder.toString();
        }

        public int charCount() {
            int count = 0;
            for (TextLine line : lines) {
                for (int i = 0; i < line.text().length(); i++) {
                    if (!Character.isWhitespace(line.text().charAt(i))) {
                        count++;
                    }
                }
            }
            return count;
        }
    }

    public record Region(
            String id,
            int pageNo,
            int order,
            int column,
            RegionType type,
            double top,
            double bottom,
            List<TextLine> lines) {

        public String text() {
            StringBuilder builder = new StringBuilder();
            for (TextLine line : lines) {
                if (!builder.isEmpty()) {
                    builder.append('\n');
                }
                builder.append(line.text());
            }
            return builder.toString();
        }
    }

    /** 步骤参数解析结果；全部由 profile 提供，没有代码默认值。 */
    public record LayoutParams(
            double lineToleranceRatio,
            double horizontalOverlapRatio,
            double lineGapFactor,
            double columnGapRatio,
            int columnMinLines,
            double headerBandRatio,
            double footerBandRatio,
            double headingScale,
            int headingMaxLines,
            double tableColumnGapRatio,
            int tableMinRows,
            double formulaSymbolRatio) {

        public static LayoutParams from(Step step) {
            StepParams params = StepParams.of(step);
            return new LayoutParams(
                    params.doubleValue("lineToleranceRatio"),
                    params.doubleValue("horizontalOverlapRatio"),
                    params.doubleValue("lineGapFactor"),
                    params.doubleValue("columnGapRatio"),
                    params.intValue("columnMinLines"),
                    params.doubleValue("headerBandRatio"),
                    params.doubleValue("footerBandRatio"),
                    params.doubleValue("headingScale"),
                    params.intValue("headingMaxLines"),
                    params.doubleValue("tableColumnGapRatio"),
                    params.intValue("tableMinRows"),
                    params.doubleValue("formulaSymbolRatio"));
        }
    }
}
