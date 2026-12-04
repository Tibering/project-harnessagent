package com.project.harnessagent.dto.processing;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record RunCreateRequest(
        @NotBlank String profileCode,
        int revision,
        @NotEmpty List<String> fileIds) {
}
