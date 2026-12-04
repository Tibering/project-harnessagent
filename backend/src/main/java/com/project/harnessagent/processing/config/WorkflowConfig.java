package com.project.harnessagent.processing.config;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.Map;

/**
 * 流程版本内容：完整描述 PDF 处理的阶段图、步骤顺序、区域规则、分片参数与限额。
 * 所有字段都必须由配置显式给出，代码不使用处理默认值。
 */
public record WorkflowConfig(
        int schemaVersion,
        String code,
        String name,
        Stages stages,
        List<Step> steps,
        Map<RegionType, RegionRule> regions,
        ChunkSpec chunk,
        Limits limits) {

    public record Stages(String initial, List<Node> nodes) {
    }

    public record Node(String id, List<String> next, boolean terminal) {
    }

    public record Step(String stage, String handler, Map<String, Object> params) {
    }

    public record RegionRule(Action action, String prefix) {
    }

    public record ChunkSpec(
            int maxChars,
            int overlapChars,
            String sentencePunctuation,
            String paragraphSeparator) {
    }

    public record Limits(long batchBytes, int maxAttempts) {
    }

    public enum Action {
        KEEP,
        DROP;

        @JsonCreator
        public static Action from(String value) {
            return value == null ? null : Action.valueOf(value.trim().toUpperCase());
        }

        @JsonValue
        public String json() {
            return name().toLowerCase();
        }
    }

    /** 区域类型固定；配置必须为每一种类型给出规则，避免隐式默认。 */
    public enum RegionType {
        HEADING("heading"),
        BODY("body"),
        TABLE("table"),
        FORMULA("formula"),
        IMAGE("image"),
        CAPTION("caption"),
        HEADER("header"),
        FOOTER("footer"),
        UNKNOWN("unknown");

        private final String jsonName;

        RegionType(String jsonName) {
            this.jsonName = jsonName;
        }

        @JsonValue
        public String jsonName() {
            return jsonName;
        }

        @JsonCreator
        public static RegionType from(String value) {
            for (RegionType type : values()) {
                if (type.jsonName.equalsIgnoreCase(value)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("未知区域类型：" + value);
        }
    }

    /** 解析出的单个步骤参数，保留原始类型供校验器检查。 */
    public Object param(Step step, String key) {
        return step.params() == null ? null : step.params().get(key);
    }

    public Node node(String id) {
        return stages.nodes().stream()
                .filter(node -> node.id().equals(id))
                .findFirst()
                .orElse(null);
    }

    @JsonProperty
    public Map<RegionType, RegionRule> regions() {
        return regions;
    }
}
