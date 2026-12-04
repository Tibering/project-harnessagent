package com.project.harnessagent.processing;

/** 测试与文档共用的完整流程配置（所有必需项都有值，没有任何隐含默认）。 */
public final class TestProfiles {

    public static final String CODE = "pdf-generic";

    public static String json() {
        return """
                {
                  "schemaVersion": 1,
                  "code": "pdf-generic",
                  "name": "PDF 通用解析",
                  "stages": {
                    "initial": "layout",
                    "nodes": [
                      {"id": "layout", "next": ["detect"], "terminal": false},
                      {"id": "detect", "next": ["ocr"], "terminal": false},
                      {"id": "ocr", "next": ["aggregate"], "terminal": false},
                      {"id": "aggregate", "next": ["chunk"], "terminal": false},
                      {"id": "chunk", "next": ["done"], "terminal": false},
                      {"id": "done", "next": [], "terminal": true},
                      {"id": "failed", "next": [], "terminal": true}
                    ]
                  },
                  "steps": [
                    {"stage": "layout", "handler": "pdfbox-layout", "params": {
                      "lineToleranceRatio": 0.6,
                      "horizontalOverlapRatio": 0.2,
                      "lineGapFactor": 1.5,
                      "columnGapRatio": 0.08,
                      "columnMinLines": 2,
                      "headerBandRatio": 0.06,
                      "footerBandRatio": 0.06,
                      "headingScale": 1.4,
                      "headingMaxLines": 2,
                      "tableColumnGapRatio": 0.02,
                      "tableMinRows": 2,
                      "formulaSymbolRatio": 0.15
                    }},
                    {"stage": "detect", "handler": "page-state", "params": {"minTextCharsPerPage": 10}},
                    {"stage": "ocr", "handler": "ollama-ocr", "params": {
                      "endpoint": "http://127.0.0.1:11434",
                      "model": "xiaomi-ocr-8k:latest",
                      "prompt": "OCR this page and output Markdown.",
                      "dpi": 150,
                      "timeoutSeconds": 120,
                      "temperature": 0.0,
                      "maxTokens": 4096
                    }},
                    {"stage": "aggregate", "handler": "reading-order", "params": {"regionSeparator": "\\n\\n"}},
                    {"stage": "chunk", "handler": "paragraph-chunker", "params": {}}
                  ],
                  "regions": {
                    "heading": {"action": "keep", "prefix": "# "},
                    "body": {"action": "keep", "prefix": ""},
                    "table": {"action": "keep", "prefix": ""},
                    "formula": {"action": "keep", "prefix": ""},
                    "image": {"action": "keep", "prefix": ""},
                    "caption": {"action": "keep", "prefix": ""},
                    "header": {"action": "drop", "prefix": ""},
                    "footer": {"action": "drop", "prefix": ""},
                    "unknown": {"action": "keep", "prefix": ""}
                  },
                  "chunk": {
                    "maxChars": 40,
                    "overlapChars": 8,
                    "sentencePunctuation": "。！？；.!?;",
                    "paragraphSeparator": "\\n"
                  },
                  "limits": {"batchBytes": 104857600, "maxAttempts": 3}
                }
                """;
    }

    private TestProfiles() {
    }
}
