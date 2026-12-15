package com.project.harnessagent.parse.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.harnessagent.common.ApiResponse;
import com.project.harnessagent.parse.dto.ParseResultDetail;
import com.project.harnessagent.parse.dto.ParseResultView;
import com.project.harnessagent.parse.service.ParseResultService;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/parse")
public class ParseController {

    private final ParseResultService resultService;

    public ParseController(ParseResultService resultService) {
        this.resultService = resultService;
    }

    @GetMapping("/results")
    public ApiResponse<List<ParseResultView>> list(
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(resultService.list(keyword));
    }

    @GetMapping("/results/{id}")
    public ApiResponse<ParseResultDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(resultService.detail(id));
    }

    @GetMapping("/results/{id}/pages/{pageNo}")
    public ApiResponse<JsonNode> page(@PathVariable UUID id, @PathVariable int pageNo) {
        return ApiResponse.ok(resultService.page(id, pageNo));
    }

    /** 裁剪图；key 必须属于该解析结果的 crops/ 前缀。 */
    @GetMapping("/results/{id}/artifacts")
    public ResponseEntity<Resource> artifact(
            @PathVariable UUID id, @RequestParam String key) {
        ParseResultService.Artifact artifact = resultService.artifact(id, key);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(artifact.contentType()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(new InputStreamResource(artifact.stream()));
    }

    @DeleteMapping("/results/{id}")
    public ApiResponse<ParseResultView> delete(@PathVariable UUID id) {
        return ApiResponse.ok(resultService.delete(id));
    }
}
