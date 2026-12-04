package com.project.harnessagent.processing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfigParser;
import com.project.harnessagent.processing.config.WorkflowConfigValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowConfigTests {

    private final WorkflowConfigParser parser = new WorkflowConfigParser();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsCompleteConfiguration() {
        WorkflowConfig config = parser.parse(TestProfiles.json());
        WorkflowConfigValidator.validate(config);

        assertThat(config.code()).isEqualTo("pdf-generic");
        assertThat(config.steps()).hasSize(5);
        assertThat(config.regions()).hasSize(WorkflowConfig.RegionType.values().length);
    }

    @Test
    void rejectsMissingChunkParameter() {
        ObjectNode node = mutate(json -> json.with("chunk").remove("maxChars"));

        assertThatThrownBy(() -> parseAndValidate(node)).isInstanceOf(BizException.class)
                .hasMessageContaining("maxChars");
    }

    @Test
    void rejectsUnknownHandler() {
        ObjectNode node = mutate(json ->
                ((ObjectNode) json.withArray("steps").get(0)).put("handler", "python-magic"));

        assertThatThrownBy(() -> parseAndValidate(node)).isInstanceOf(BizException.class)
                .hasMessageContaining("未知处理器");
    }

    @Test
    void rejectsStepOrderThatDoesNotFollowGraph() {
        ObjectNode node = mutate(json ->
                ((ObjectNode) json.withArray("steps").get(1)).put("stage", "aggregate"));

        assertThatThrownBy(() -> parseAndValidate(node)).isInstanceOf(BizException.class)
                .hasMessageContaining("步骤顺序");
    }

    @Test
    void rejectsMissingRegionRule() {
        ObjectNode node = mutate(json -> json.with("regions").remove("header"));

        assertThatThrownBy(() -> parseAndValidate(node)).isInstanceOf(BizException.class)
                .hasMessageContaining("缺少区域规则");
    }

    @Test
    void rejectsUnknownField() {
        ObjectNode node = mutate(json -> json.with("chunk").put("magicDefault", 1));

        assertThatThrownBy(() -> parseAndValidate(node)).isInstanceOf(BizException.class)
                .hasMessageContaining("magicDefault");
    }

    private void parseAndValidate(ObjectNode node) {
        WorkflowConfigValidator.validate(parser.parse(node.toString()));
    }

    private ObjectNode mutate(java.util.function.Consumer<ObjectNode> mutation) {
        try {
            ObjectNode node = (ObjectNode) mapper.readTree(TestProfiles.json());
            mutation.accept(node);
            return node;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
