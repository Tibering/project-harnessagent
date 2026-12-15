package com.project.harnessagent.parse.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.entity.parse.ParseResultEntity;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.mapper.parse.ParseResultMapper;
import com.project.harnessagent.mapper.parse.ParseResultRow;
import com.project.harnessagent.parse.config.ParseProperties;
import com.project.harnessagent.parse.crop.RegionCropper;
import com.project.harnessagent.parse.dto.ParseContext;
import com.project.harnessagent.parse.dto.ParseResultDetail;
import com.project.harnessagent.parse.dto.ParseResultView;
import com.project.harnessagent.parse.postprocess.BlockOrderNormalizer;
import com.project.harnessagent.parse.postprocess.ChartPageFolder;
import com.project.harnessagent.parse.postprocess.FigureRegionMerger;
import com.project.harnessagent.parse.postprocess.PdfFigureExtractor;
import com.project.harnessagent.parse.store.ParseArtifactStore;
import com.project.harnessagent.service.file.FileTimes;
import com.project.harnessagent.service.file.TenantContext;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 解析结果落库与读取：DB 存元数据，MinIO 存原始 JSON、页 JSON、裁剪图。
 */
@Service
public class ParseResultService {

    private static final Logger log = LoggerFactory.getLogger(ParseResultService.class);
    private static final String SCHEMA_VERSION = "layout-parsing-v1";
    private static final Set<String> CROP_LABELS =
            Set.of("table", "formula", "image", "figure", "chart");

    private final ParseResultMapper resultMapper;
    private final FileMapper fileMapper;
    private final ParseArtifactStore store;
    private final RegionCropper cropper;
    private final PdfFigureExtractor figureExtractor;
    private final ParseProperties parseProperties;
    private final ObjectMapper objectMapper;
    private final TenantContext tenantContext;

    public ParseResultService(
            ParseResultMapper resultMapper,
            FileMapper fileMapper,
            ParseArtifactStore store,
            RegionCropper cropper,
            PdfFigureExtractor figureExtractor,
            ParseProperties parseProperties,
            ObjectMapper objectMapper,
            TenantContext tenantContext) {
        this.resultMapper = resultMapper;
        this.fileMapper = fileMapper;
        this.store = store;
        this.cropper = cropper;
        this.figureExtractor = figureExtractor;
        this.parseProperties = parseProperties;
        this.objectMapper = objectMapper;
        this.tenantContext = tenantContext;
    }

    /** 保存一次成功的 V3 解析；返回 resultId。 */
    public UUID save(ParseContext context, JsonNode result, byte[] sourceBytes) {
        String prefix = store.prefix(context.tenantId(), context.fileId(), context.jobId());
        UUID id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        int generation = resultMapper.selectMaxGeneration(context.fileId()) + 1;
        try {
            store.putGzipJson(
                    store.resultKey(context.tenantId(), context.fileId(), context.jobId()), result);

            JsonNode pages = result.path("result").path("layoutParsingResults");
            ObjectNode manifest = objectMapper.createObjectNode();
            manifest.put("resultId", id.toString());
            manifest.put("fileId", context.fileId().toString());
            manifest.put("fileName", context.fileName());
            manifest.put("jobId", context.jobId().toString());
            manifest.put("generation", generation);
            manifest.put("parserVersion", context.parserVersion());
            manifest.put("schemaVersion", SCHEMA_VERSION);
            manifest.put("createdAt", now.toString());
            manifest.put("pageCount", pages.size());
            ArrayNode pageSummaries = manifest.putArray("pages");

            int blockTotal = 0;
            int tableTotal = 0;
            int formulaTotal = 0;
            int imageTotal = 0;

            for (int i = 0; i < pages.size(); i++) {
                JsonNode sourcePage = pages.get(i);
                ObjectNode page = sourcePage.deepCopy();
                JsonNode pruned = sourcePage.path("prunedResult");
                int width = pruned.path("width").asInt(0);
                int height = pruned.path("height").asInt(0);
                if (parseProperties.isFigureFallbackEnabled()) {
                    int nativeFigures = FigureRegionMerger.merge(
                            page,
                            figureExtractor.extract(sourceBytes, i + 1, width, height));
                    if (nativeFigures > 0) {
                        log.info("原生图框兜底：fileId={}, page={}, figures={}",
                                context.fileId(), i + 1, nativeFigures);
                    }
                }
                if (parseProperties.isChartPageFallbackEnabled()) {
                    boolean folded = ChartPageFolder.fold(page, width, height);
                    if (folded) {
                        log.info("整页图片兜底：fileId={}, page={}, textBlocks={}",
                                context.fileId(), i + 1, pruned.path("parsing_res_list").size());
                    }
                }
                JsonNode pageBlocks = page.path("prunedResult").path("parsing_res_list");
                ArrayNode blocks = pageBlocks.isArray()
                        ? (ArrayNode) pageBlocks
                        : objectMapper.createArrayNode();

                int tableCount = 0;
                int formulaCount = 0;
                int imageCount = 0;
                for (int j = 0; j < blocks.size(); j++) {
                    JsonNode block = blocks.get(j);
                    String label = block.path("block_label").asText("");
                    if ("table".equals(label)) {
                        tableCount++;
                    } else if ("formula".equals(label)) {
                        formulaCount++;
                    } else if ("image".equals(label) || "figure".equals(label) || "chart".equals(label)) {
                        imageCount++;
                    }
                    if (CROP_LABELS.contains(label)) {
                        cropBlock(context, i + 1, j, label, block, width, height, sourceBytes);
                    }
                }

                BlockOrderNormalizer.normalize(page);

                String pageKey = store.pageKey(
                        context.tenantId(), context.fileId(), context.jobId(), i + 1);
                store.putJson(pageKey, page);

                ObjectNode summary = pageSummaries.addObject();
                summary.put("pageNo", i + 1);
                summary.put("width", width);
                summary.put("height", height);
                summary.put("pageKey", pageKey);
                summary.put("blockCount", blocks.size());
                summary.put("tableCount", tableCount);
                summary.put("formulaCount", formulaCount);
                summary.put("imageCount", imageCount);

                blockTotal += blocks.size();
                tableTotal += tableCount;
                formulaTotal += formulaCount;
                imageTotal += imageCount;
            }

            store.putJson(
                    store.manifestKey(context.tenantId(), context.fileId(), context.jobId()),
                    manifest);

            ParseResultEntity entity = new ParseResultEntity();
            entity.setId(id);
            entity.setFileId(context.fileId());
            entity.setTenantId(context.tenantId());
            entity.setJobId(context.jobId());
            entity.setGeneration(generation);
            entity.setStatus("succeeded");
            entity.setResultKey(store.resultKey(
                    context.tenantId(), context.fileId(), context.jobId()));
            entity.setManifestKey(store.manifestKey(
                    context.tenantId(), context.fileId(), context.jobId()));
            entity.setPageCount(pages.size());
            entity.setBlockCount(blockTotal);
            entity.setTableCount(tableTotal);
            entity.setFormulaCount(formulaTotal);
            entity.setImageCount(imageTotal);
            entity.setParserVersion(context.parserVersion());
            entity.setSchemaVersion(SCHEMA_VERSION);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            resultMapper.insert(entity);
            log.info("解析结果已保存：resultId={}, fileId={}, pages={}, blocks={}, tables={}",
                    id, context.fileId(), pages.size(), blockTotal, tableTotal);
            return id;
        } catch (RuntimeException ex) {
            store.deletePrefix(prefix);
            throw ex;
        }
    }

    public List<ParseResultView> list(String keyword) {
        List<ParseResultRow> rows = resultMapper.selectResultList(
                tenantContext.tenantId(),
                keyword == null ? null : keyword.trim());
        List<ParseResultView> items = new ArrayList<>(rows.size());
        for (ParseResultRow row : rows) {
            items.add(view(row));
        }
        return items;
    }

    public ParseResultDetail detail(UUID id) {
        ParseResultEntity entity = require(id);
        FileEntity file = requireFile(entity.getFileId());
        JsonNode manifest = store.readJson(entity.getManifestKey());
        return new ParseResultDetail(view(entity, file), manifest);
    }

    public JsonNode page(UUID id, int pageNo) {
        ParseResultEntity entity = require(id);
        JsonNode manifest = store.readJson(entity.getManifestKey());
        for (JsonNode page : manifest.path("pages")) {
            if (page.path("pageNo").asInt() == pageNo) {
                return store.readJson(page.path("pageKey").asText());
            }
        }
        throw new BizException(ErrorCode.NOT_FOUND, "解析页不存在");
    }

    public Artifact artifact(UUID id, String key) {
        ParseResultEntity entity = require(id);
        String prefix = store.prefix(
                entity.getTenantId(), entity.getFileId(), entity.getJobId()) + "crops/";
        if (key == null || !key.startsWith(prefix)) {
            throw new BizException(ErrorCode.NOT_FOUND, "裁剪图不存在");
        }
        return new Artifact(store.open(key), "image/png");
    }

    public ParseResultView delete(UUID id) {
        ParseResultEntity entity = require(id);
        FileEntity file = requireFile(entity.getFileId());
        store.deletePrefix(store.prefix(
                entity.getTenantId(), entity.getFileId(), entity.getJobId()));
        resultMapper.deleteById(id);
        log.info("解析结果已删除：resultId={}, fileId={}", id, entity.getFileId());
        return view(entity, file);
    }

    /** 文件硬删除前调用：清掉该文件的解析元数据与对象。 */
    public void deleteByFile(UUID fileId) {
        List<ParseResultEntity> rows = resultMapper.selectByFileId(fileId);
        for (ParseResultEntity row : rows) {
            store.deletePrefix(store.prefix(row.getTenantId(), row.getFileId(), row.getJobId()));
            resultMapper.deleteById(row.getId());
            log.info("随文件清理解析结果：resultId={}, fileId={}", row.getId(), fileId);
        }
    }

    private void cropBlock(
            ParseContext context,
            int pageNo,
            int blockIndex,
            String label,
            JsonNode block,
            int width,
            int height,
            byte[] sourceBytes) {
        int[] bbox = bboxOf(block.path("block_bbox"));
        if (bbox == null) {
            return;
        }
        try {
            byte[] png = cropper.crop(sourceBytes, pageNo, bbox, width, height);
            if (png == null) {
                return;
            }
            String key = store.cropKey(
                    context.tenantId(), context.fileId(), context.jobId(), pageNo, blockIndex, label);
            store.putCrop(key, png);
            ((ObjectNode) block).put("cropKey", key);
        } catch (RuntimeException ex) {
            log.warn("裁剪产物保存失败：fileId={}, page={}, label={}",
                    context.fileId(), pageNo, label, ex);
        }
    }

    private static int[] bboxOf(JsonNode node) {
        if (node == null || !node.isArray() || node.size() < 4) {
            return null;
        }
        int[] bbox = new int[4];
        for (int i = 0; i < 4; i++) {
            bbox[i] = node.get(i).asInt();
        }
        return bbox;
    }

    private ParseResultEntity require(UUID id) {
        ParseResultEntity entity = resultMapper.selectOne(new LambdaQueryWrapper<ParseResultEntity>()
                .eq(ParseResultEntity::getId, id)
                .eq(ParseResultEntity::getTenantId, tenantContext.tenantId())
                .isNull(ParseResultEntity::getDeletedAt)
                .last("limit 1"));
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "解析结果不存在");
        }
        return entity;
    }

    private FileEntity requireFile(UUID fileId) {
        FileEntity file = fileMapper.selectById(fileId);
        if (file == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件不存在");
        }
        return file;
    }

    private static ParseResultView view(ParseResultRow row) {
        return new ParseResultView(
                row.getId().toString(),
                row.getFileId().toString(),
                row.getFileName(),
                row.getExt(),
                row.getJobId().toString(),
                row.getGeneration(),
                row.getPageCount(),
                row.getBlockCount(),
                row.getTableCount(),
                row.getFormulaCount(),
                row.getImageCount(),
                row.getParserVersion(),
                FileTimes.format(row.getCreatedAt()));
    }

    private static ParseResultView view(ParseResultEntity entity, FileEntity file) {
        return new ParseResultView(
                entity.getId().toString(),
                entity.getFileId().toString(),
                file.getName(),
                file.getExt(),
                entity.getJobId().toString(),
                entity.getGeneration(),
                entity.getPageCount(),
                entity.getBlockCount(),
                entity.getTableCount(),
                entity.getFormulaCount(),
                entity.getImageCount(),
                entity.getParserVersion(),
                FileTimes.format(entity.getCreatedAt()));
    }

    public record Artifact(InputStream stream, String contentType) {
    }
}
