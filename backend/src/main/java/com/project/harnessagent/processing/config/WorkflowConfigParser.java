package com.project.harnessagent.processing.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * 严格解析流程版本 JSON：未知字段、未知枚举、空值都直接拒绝，避免拼写错误被静默忽略。
 */
@Component
public class WorkflowConfigParser {

    private final ObjectMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();

    public WorkflowConfig parse(String json) {
        if (json == null || json.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "流程配置不能为空");
        }
        try {
            return mapper.readValue(json, WorkflowConfig.class);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.VALIDATION_FAILED,
                    "流程配置无法解析：" + ex.getMessage());
        }
    }
}
