package com.project.harnessagent.processing;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 手工联调用的样例 PDF 生成器：java -cp ... SamplePdfWriter &lt;输出目录&gt;
 * 生成 single-column.pdf（文字版）与 image-only.pdf（扫描页，用于验证 OCR 分支）。
 */
public final class SamplePdfWriter {

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args.length > 0 ? args[0] : ".");
        Files.createDirectories(dir);
        System.out.println(PdfFixtures.singleColumn(dir));
        System.out.println(PdfFixtures.imageOnly(dir));
    }

    private SamplePdfWriter() {
    }
}
