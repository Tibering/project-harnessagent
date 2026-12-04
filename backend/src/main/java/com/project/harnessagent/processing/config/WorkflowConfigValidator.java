package com.project.harnessagent.processing.config;

import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.processing.config.WorkflowConfig.Node;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionRule;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionType;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import com.project.harnessagent.processing.handler.HandlerCatalog;
import com.project.harnessagent.processing.handler.HandlerCatalog.Descriptor;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 配置完整性校验：任何必需项缺失、类型不对、步骤顺序与状态图不一致都拒绝，
 * 不使用代码默认值兜底。
 */
public final class WorkflowConfigValidator {

    private static final Pattern CODE = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");

    public static void validate(WorkflowConfig config) {
        if (config == null) {
            throw invalid("流程配置不能为空");
        }
        if (config.schemaVersion() != 1) {
            throw invalid("不支持的配置版本：" + config.schemaVersion());
        }
        requireCode(config.code());
        requireText(config.name(), "name");
        validateStages(config.stages());
        validateSteps(config);
        validateRegions(config.regions());
        validateChunk(config.chunk());
        validateLimits(config.limits());
    }

    private static void requireCode(String code) {
        requireText(code, "code");
        if (!CODE.matcher(code).matches()) {
            throw invalid("code 只能是小写字母、数字与连字符：" + code);
        }
    }

    private static void validateStages(WorkflowConfig.Stages stages) {
        if (stages == null || stages.nodes() == null || stages.nodes().isEmpty()) {
            throw invalid("stages.nodes 不能为空");
        }
        requireText(stages.initial(), "stages.initial");
        Set<String> ids = new HashSet<>();
        boolean hasTerminal = false;
        for (Node node : stages.nodes()) {
            requireText(node.id(), "stages.nodes[].id");
            if (!ids.add(node.id())) {
                throw invalid("阶段 id 重复：" + node.id());
            }
            hasTerminal |= node.terminal();
        }
        if (!ids.contains(stages.initial())) {
            throw invalid("初始阶段不存在：" + stages.initial());
        }
        for (Node node : stages.nodes()) {
            List<String> next = node.next() == null ? List.of() : node.next();
            if (node.terminal() && !next.isEmpty()) {
                throw invalid("终态不能再有 next：" + node.id());
            }
            if (!node.terminal() && next.isEmpty()) {
                throw invalid("非终态必须有 next：" + node.id());
            }
            for (String target : next) {
                if (!ids.contains(target)) {
                    throw invalid("阶段 " + node.id() + " 指向不存在的阶段：" + target);
                }
            }
        }
        if (!hasTerminal) {
            throw invalid("状态图至少需要一个终态");
        }
    }

    private static void validateSteps(WorkflowConfig config) {
        List<Step> steps = config.steps();
        if (steps == null || steps.isEmpty()) {
            throw invalid("steps 不能为空");
        }
        if (config.node(steps.get(0).stage()) == null) {
            throw invalid("首个步骤所在阶段不存在：" + steps.get(0).stage());
        }
        if (!config.stages().initial().equals(steps.get(0).stage())) {
            throw invalid("首个步骤必须从初始阶段开始：" + config.stages().initial());
        }
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            requireText(step.stage(), "steps[].stage");
            requireText(step.handler(), "steps[].handler");
            Node node = config.node(step.stage());
            if (node == null) {
                throw invalid("步骤所在阶段不存在：" + step.stage());
            }
            if (!HandlerCatalog.known(step.handler())) {
                throw invalid("未知处理器：" + step.handler() + "，可用："
                        + String.join(", ", HandlerCatalog.ids()));
            }
            validateParams(step);
            if (i + 1 < steps.size()) {
                String nextStage = steps.get(i + 1).stage();
                List<String> next = node.next() == null ? List.of() : node.next();
                if (!next.contains(nextStage)) {
                    throw invalid("步骤顺序与状态图不一致：" + step.stage() + " 的 next 不包含 "
                            + nextStage);
                }
            }
        }
    }

    private static void validateParams(Step step) {
        Descriptor descriptor = HandlerCatalog.require(step.handler());
        Map<String, Object> params = step.params() == null ? Map.of() : step.params();
        for (String required : descriptor.required()) {
            if (!params.containsKey(required) || params.get(required) == null) {
                throw invalid("处理器 " + step.handler() + " 缺少参数：" + required);
            }
        }
        Set<String> allowed = new HashSet<>(descriptor.required());
        allowed.addAll(descriptor.optional());
        for (String key : params.keySet()) {
            if (!allowed.contains(key)) {
                throw invalid("处理器 " + step.handler() + " 不支持参数：" + key);
            }
        }
        switch (step.handler()) {
            case "page-state" -> requireInteger(params, "minTextCharsPerPage", 0);
            case "pdfbox-layout" -> {
                requireRatio(params, "lineToleranceRatio");
                requireRatio(params, "horizontalOverlapRatio");
                requirePositiveNumber(params, "lineGapFactor");
                requireRatio(params, "columnGapRatio");
                requireInteger(params, "columnMinLines", 1);
                requireRatio(params, "headerBandRatio");
                requireRatio(params, "footerBandRatio");
                requirePositiveNumber(params, "headingScale");
                requireInteger(params, "headingMaxLines", 1);
                requireRatio(params, "tableColumnGapRatio");
                requireInteger(params, "tableMinRows", 1);
                requireRatio(params, "formulaSymbolRatio");
            }
            case "ollama-ocr" -> {
                requireText(String.valueOf(params.get("endpoint")), "ollama-ocr.endpoint");
                requireText(String.valueOf(params.get("model")), "ollama-ocr.model");
                requireText(String.valueOf(params.get("prompt")), "ollama-ocr.prompt");
                requireInteger(params, "dpi", 1);
                requireInteger(params, "timeoutSeconds", 1);
                requireInteger(params, "maxTokens", 1);
                requireNumber(params, "temperature", 0);
            }
            case "reading-order" -> {
                Object separator = params.get("regionSeparator");
                if (!(separator instanceof String)) {
                    throw invalid("reading-order.regionSeparator 必须是字符串");
                }
            }
            default -> {
                // paragraph-chunker 的参数来自 chunk 段，步骤本身不接受额外参数
            }
        }
    }

    private static void validateRegions(Map<RegionType, RegionRule> regions) {
        if (regions == null) {
            throw invalid("regions 不能为空");
        }
        for (RegionType type : RegionType.values()) {
            RegionRule rule = regions.get(type);
            if (rule == null) {
                throw invalid("缺少区域规则：" + type.jsonName());
            }
            if (rule.action() == null) {
                throw invalid("区域 " + type.jsonName() + " 缺少 action");
            }
            if (rule.prefix() == null) {
                throw invalid("区域 " + type.jsonName() + " 缺少 prefix");
            }
        }
    }

    private static void validateChunk(WorkflowConfig.ChunkSpec chunk) {
        if (chunk == null) {
            throw invalid("chunk 不能为空");
        }
        if (chunk.maxChars() < 1) {
            throw invalid("chunk.maxChars 必须大于 0");
        }
        if (chunk.overlapChars() < 0 || chunk.overlapChars() >= chunk.maxChars()) {
            throw invalid("chunk.overlapChars 必须 >= 0 且小于 maxChars");
        }
        requirePresent(chunk.sentencePunctuation(), "chunk.sentencePunctuation");
        requirePresent(chunk.paragraphSeparator(), "chunk.paragraphSeparator");
    }

    private static void validateLimits(WorkflowConfig.Limits limits) {
        if (limits == null) {
            throw invalid("limits 不能为空");
        }
        if (limits.batchBytes() <= 0) {
            throw invalid("limits.batchBytes 必须大于 0");
        }
        if (limits.maxAttempts() < 1) {
            throw invalid("limits.maxAttempts 必须 >= 1");
        }
    }

    private static void requireRatio(Map<String, Object> params, String key) {
        double value = requireNumber(params, key, 0);
        if (value <= 0 || value > 1) {
            throw invalid(key + " 必须在 (0,1] 之间");
        }
    }

    private static void requirePositiveNumber(Map<String, Object> params, String key) {
        if (requireNumber(params, key, 0) <= 0) {
            throw invalid(key + " 必须大于 0");
        }
    }

    private static double requireNumber(Map<String, Object> params, String key, double min) {
        Object raw = params.get(key);
        if (!(raw instanceof Number number)) {
            throw invalid(key + " 必须是数字");
        }
        double value = number.doubleValue();
        if (value < min) {
            throw invalid(key + " 不能小于 " + min);
        }
        return value;
    }

    private static void requireInteger(Map<String, Object> params, String key, int min) {
        Object raw = params.get(key);
        if (!(raw instanceof Number number)) {
            throw invalid(key + " 必须是整数");
        }
        double value = number.doubleValue();
        if (value != Math.rint(value)) {
            throw invalid(key + " 必须是整数");
        }
        if (value < min) {
            throw invalid(key + " 不能小于 " + min);
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw invalid(field + " 不能为空");
        }
    }

    /** 分隔符允许是换行等空白字符，只要求存在。 */
    private static void requirePresent(String value, String field) {
        if (value == null || value.isEmpty()) {
            throw invalid(field + " 不能为空");
        }
    }

    private static BizException invalid(String message) {
        return new BizException(ErrorCode.VALIDATION_FAILED, message);
    }

    private WorkflowConfigValidator() {
    }
}
