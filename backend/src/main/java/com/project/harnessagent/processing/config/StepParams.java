package com.project.harnessagent.processing.config;

import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import java.util.Map;

/** 步骤参数的类型化读取；调用前配置已通过校验，这里仍防御性检查。 */
public record StepParams(Map<String, Object> values) {

    public static StepParams of(WorkflowConfig.Step step) {
        return new StepParams(step.params() == null ? Map.of() : step.params());
    }

    public int intValue(String key) {
        Object value = require(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        throw malformed(key);
    }

    public double doubleValue(String key) {
        Object value = require(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        throw malformed(key);
    }

    public String text(String key) {
        Object value = require(key);
        if (value instanceof String text) {
            return text;
        }
        throw malformed(key);
    }

    private Object require(String key) {
        Object value = values.get(key);
        if (value == null) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "缺少步骤参数：" + key);
        }
        return value;
    }

    private BizException malformed(String key) {
        return new BizException(ErrorCode.VALIDATION_FAILED, "步骤参数类型不正确：" + key);
    }
}
