package com.project.harnessagent.processing.handler;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 可用处理器清单：校验阶段只能从这里选，处理器本身由 Spring 注入。
 * required 列出该处理器必须显式提供的参数，缺一即视为配置不完整。
 */
public final class HandlerCatalog {

    public record Descriptor(String id, Set<String> required, Set<String> optional) {
    }

    private static final Map<String, Descriptor> HANDLERS = new LinkedHashMap<>();

    static {
        register(new Descriptor("page-state", Set.of("minTextCharsPerPage"), Set.of()));
        register(new Descriptor("pdfbox-layout", Set.of(
                "lineToleranceRatio",
                "horizontalOverlapRatio",
                "lineGapFactor",
                "columnGapRatio",
                "columnMinLines",
                "headerBandRatio",
                "footerBandRatio",
                "headingScale",
                "headingMaxLines",
                "tableColumnGapRatio",
                "tableMinRows",
                "formulaSymbolRatio"), Set.of()));
        register(new Descriptor("ollama-ocr", Set.of(
                "endpoint",
                "model",
                "prompt",
                "dpi",
                "timeoutSeconds",
                "temperature",
                "maxTokens"), Set.of()));
        register(new Descriptor("reading-order", Set.of("regionSeparator"), Set.of()));
        register(new Descriptor("paragraph-chunker", Set.of(), Set.of()));
    }

    private static void register(Descriptor descriptor) {
        HANDLERS.put(descriptor.id(), descriptor);
    }

    public static boolean known(String id) {
        return HANDLERS.containsKey(id);
    }

    public static Descriptor require(String id) {
        Descriptor descriptor = HANDLERS.get(id);
        if (descriptor == null) {
            throw new IllegalArgumentException("未知处理器：" + id);
        }
        return descriptor;
    }

    public static Set<String> ids() {
        return HANDLERS.keySet();
    }

    private HandlerCatalog() {
    }
}
