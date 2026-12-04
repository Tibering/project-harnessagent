package com.project.harnessagent.processing;

import com.project.harnessagent.common.ApiResponse;
import com.project.harnessagent.dto.processing.ProfileCreateRequest;
import com.project.harnessagent.dto.processing.ProfileSummaryResponse;
import com.project.harnessagent.dto.processing.ProfileVersionResponse;
import com.project.harnessagent.dto.processing.RunCreateRequest;
import com.project.harnessagent.dto.processing.RunResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** PDF 处理流程：方案/版本管理与批次运行。 */
@RestController
@RequestMapping("/processing")
public class ProcessingController {

    private final ProfileService profileService;
    private final RunService runService;

    public ProcessingController(ProfileService profileService, RunService runService) {
        this.profileService = profileService;
        this.runService = runService;
    }

    @PostMapping("/profiles")
    public ApiResponse<ProfileVersionResponse> create(@Valid @RequestBody ProfileCreateRequest request) {
        return ApiResponse.ok(profileService.create(
                request.code(), request.name(), request.configuration()));
    }

    @GetMapping("/profiles")
    public ApiResponse<List<ProfileSummaryResponse>> list() {
        return ApiResponse.ok(profileService.list());
    }

    @PostMapping("/profiles/{code}/versions")
    public ApiResponse<ProfileVersionResponse> publish(
            @PathVariable String code, @Valid @RequestBody ProfileCreateRequest request) {
        return ApiResponse.ok(profileService.publish(code, request.configuration()));
    }

    @GetMapping("/profiles/{code}/versions/{revision}")
    public ApiResponse<ProfileVersionResponse> version(
            @PathVariable String code, @PathVariable int revision) {
        return ApiResponse.ok(profileService.version(code, revision));
    }

    @PostMapping("/runs")
    public ApiResponse<RunResponse> createRun(@Valid @RequestBody RunCreateRequest request) {
        return ApiResponse.ok(runService.create(request));
    }

    @GetMapping("/runs/{id}")
    public ApiResponse<RunResponse> run(@PathVariable UUID id) {
        return ApiResponse.ok(runService.status(id));
    }
}
