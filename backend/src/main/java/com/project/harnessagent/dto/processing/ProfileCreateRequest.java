package com.project.harnessagent.dto.processing;

import jakarta.validation.constraints.NotBlank;

/** 新建方案：code 同时写在 configuration 里，必须一致。 */
public record ProfileCreateRequest(
        @NotBlank String code,
        @NotBlank String name,
        @NotBlank String configuration) {
}
