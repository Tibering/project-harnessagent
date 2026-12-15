package com.project.harnessagent.ocr.web;

import com.project.harnessagent.ocr.dto.OcrJobView;
import com.project.harnessagent.ocr.job.OcrJobService;

import com.project.harnessagent.common.ApiResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * OCR 是异步接口：提交拿 jobId，再轮询任务。
 * 上传文件仍在文件域，这里只接受已存在的文件 id。
 */
@RestController
@RequestMapping("/ocr")
public class OcrController {

    private final OcrJobService jobService;

    public OcrController(OcrJobService jobService) {
        this.jobService = jobService;
    }

    @PostMapping("/files/{fileId}")
    public ApiResponse<OcrJobView> submit(@PathVariable UUID fileId) {
        return ApiResponse.ok(jobService.submit(fileId));
    }

    @GetMapping("/jobs/{jobId}")
    public ApiResponse<OcrJobView> job(@PathVariable UUID jobId) {
        return ApiResponse.ok(jobService.job(jobId));
    }
}
