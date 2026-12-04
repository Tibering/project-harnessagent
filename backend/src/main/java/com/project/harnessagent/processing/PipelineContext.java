package com.project.harnessagent.processing;

import com.project.harnessagent.processing.chunk.Chunker;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionType;
import com.project.harnessagent.processing.ocr.OcrClient;
import com.project.harnessagent.processing.ocr.OcrCacheStore;
import com.project.harnessagent.processing.pdf.PdfLayout;
import com.project.harnessagent.processing.pdf.PdfLayout.Region;
import com.project.harnessagent.processing.pdf.PdfLayoutReader;
import com.project.harnessagent.processing.pdf.RegionClassifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** 一次 PDF 处理的共享状态；处理器只读写这里。 */
public class PipelineContext {

    public record Block(String regionId, int pageNo, int order, RegionType type, String text) {
    }

    private final UUID fileId;
    private final String tenantId;
    private final String contentHash;
    private final Path pdf;
    private final WorkflowConfig config;
    private final PdfLayoutReader layoutReader;
    private final RegionClassifier regionClassifier;
    private final Chunker chunker;
    private final OcrClient ocrClient;
    private final OcrCacheStore ocrCache;
    private final String renderKey;

    private PdfLayout layout;
    private final Set<Integer> ocrPages = new TreeSet<>();
    private final List<Region> regions = new ArrayList<>();
    private final List<Block> blocks = new ArrayList<>();
    private List<String> chunks = List.of();

    public PipelineContext(
            UUID fileId,
            String tenantId,
            String contentHash,
            Path pdf,
            WorkflowConfig config,
            PdfLayoutReader layoutReader,
            RegionClassifier regionClassifier,
            Chunker chunker,
            OcrClient ocrClient,
            OcrCacheStore ocrCache,
            String renderKey) {
        this.fileId = fileId;
        this.tenantId = tenantId;
        this.contentHash = contentHash;
        this.pdf = pdf;
        this.config = config;
        this.layoutReader = layoutReader;
        this.regionClassifier = regionClassifier;
        this.chunker = chunker;
        this.ocrClient = ocrClient;
        this.ocrCache = ocrCache;
        this.renderKey = renderKey;
    }

    public UUID fileId() {
        return fileId;
    }

    public String tenantId() {
        return tenantId;
    }

    public String contentHash() {
        return contentHash;
    }

    public Path pdf() {
        return pdf;
    }

    public WorkflowConfig config() {
        return config;
    }

    public PdfLayoutReader layoutReader() {
        return layoutReader;
    }

    public RegionClassifier regionClassifier() {
        return regionClassifier;
    }

    public Chunker chunker() {
        return chunker;
    }

    public OcrClient ocrClient() {
        return ocrClient;
    }

    public OcrCacheStore ocrCache() {
        return ocrCache;
    }

    public String renderKey() {
        return renderKey;
    }

    public PdfLayout layout() {
        return layout;
    }

    public void setLayout(PdfLayout layout) {
        this.layout = layout;
    }

    public Set<Integer> ocrPages() {
        return ocrPages;
    }

    public boolean needsOcr(int pageNo) {
        return ocrPages.contains(pageNo);
    }

    public List<Region> regions() {
        return regions;
    }

    public void addRegion(Region region) {
        regions.add(region);
    }

    public void addRegions(List<Region> batch) {
        regions.addAll(batch);
    }

    /** OCR 结果替换该页的原生区域，避免同一页出现两份文本。 */
    public void removeRegions(int pageNo) {
        regions.removeIf(region -> region.pageNo() == pageNo);
    }

    public List<Block> blocks() {
        return blocks;
    }

    public void setBlocks(List<Block> blocks) {
        this.blocks.clear();
        this.blocks.addAll(blocks);
    }

    public List<String> chunks() {
        return chunks;
    }

    public void setChunks(List<String> chunks) {
        this.chunks = List.copyOf(chunks);
    }
}
