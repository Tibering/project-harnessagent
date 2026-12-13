package com.project.harnessagent.ocr.client.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/**
 * 对应 PP-StructureV3 serving 的 InferRequest（POST /layout-parsing）。
 *
 * <p>字段与 deploy/paddleocr/pp-structure-v3-openapi.json 对齐；只序列化非空字段。
 * file 为裸 Base64 或 http(s) URL；fileType 0 = PDF，1 = 图片。
 */
@Getter
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LayoutParsingRequest {

    private final String file;
    private final Integer fileType;

    private final List<String> outputFormats;
    private final Boolean useDocOrientationClassify;
    private final Boolean useDocUnwarping;
    private final Boolean useTextlineOrientation;
    private final Boolean useSealRecognition;
    private final Boolean useTableRecognition;
    private final Boolean useFormulaRecognition;
    private final Boolean useChartRecognition;
    private final Boolean useRegionDetection;
    private final Boolean formatBlockContent;
    private final Object layoutThreshold;
    private final Boolean layoutNms;
    private final Object layoutUnclipRatio;
    private final Object layoutMergeBboxesMode;

    private final Integer textDetLimitSideLen;
    private final String textDetLimitType;
    private final Double textDetThresh;
    private final Double textDetBoxThresh;
    private final Double textDetUnclipRatio;
    private final Double textRecScoreThresh;

    private final Integer sealDetLimitSideLen;
    private final String sealDetLimitType;
    private final Double sealDetThresh;
    private final Double sealDetBoxThresh;
    private final Double sealDetUnclipRatio;
    private final Double sealRecScoreThresh;

    private final Boolean useWiredTableCellsTransToHtml;
    private final Boolean useWirelessTableCellsTransToHtml;
    private final Boolean useTableOrientationClassify;
    private final Boolean useOcrResultsWithTableCells;
    private final Boolean useE2eWiredTableRecModel;
    private final Boolean useE2eWirelessTableRecModel;
    private final List<String> markdownIgnoreLabels;
    private final Boolean prettifyMarkdown;
    private final Boolean showFormulaNumber;
    private final Boolean returnMarkdownImages;

    private final Boolean visualize;
    private final String logId;

    /** 文档解析默认组合：表格/公式/区域开，方向矫正、图表、印章、图片回传关。 */
    public static LayoutParsingRequest forFile(String file, int fileType) {
        return builder()
                .file(file)
                .fileType(fileType)
                .useDocOrientationClassify(false)
                .useDocUnwarping(false)
                .useTextlineOrientation(false)
                .useSealRecognition(false)
                .useTableRecognition(true)
                .useFormulaRecognition(true)
                .useChartRecognition(false)
                .useRegionDetection(true)
                .formatBlockContent(false)
                .useTableOrientationClassify(false)
                .useOcrResultsWithTableCells(true)
                .prettifyMarkdown(true)
                .showFormulaNumber(false)
                .returnMarkdownImages(false)
                .build();
    }
}
