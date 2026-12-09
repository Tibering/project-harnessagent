package com.project.harnessagent.controller.file;

import com.project.harnessagent.common.ApiResponse;
import com.project.harnessagent.dto.file.FileChunkResponse;
import com.project.harnessagent.dto.file.FileResponse;
import com.project.harnessagent.dto.file.PageResponse;
import com.project.harnessagent.dto.file.UploadResponse;
import com.project.harnessagent.service.file.FileService;
import com.project.harnessagent.service.file.FileUploadService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/files")
public class FileController {

    private final FileService fileService;
    private final FileUploadService uploadService;

    public FileController(FileService fileService, FileUploadService uploadService) {
        this.fileService = fileService;
        this.uploadService = uploadService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<UploadResponse> upload(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(uploadService.upload(file));
    }

    @GetMapping
    public ApiResponse<PageResponse<FileResponse>> list(
            @RequestParam(defaultValue = "active") String view,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "5") int size) {
        return ApiResponse.ok(fileService.list(view, status, keyword, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<FileResponse> detail(@PathVariable UUID id) {
        return ApiResponse.ok(fileService.detail(id));
    }

    @GetMapping("/{id}/chunks")
    public ApiResponse<PageResponse<FileChunkResponse>> chunks(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(fileService.chunks(id, page, size));
    }

    /** 原文件流，供详情页 PDF 查看器使用。 */
    @GetMapping("/{id}/content")
    public ResponseEntity<Resource> content(@PathVariable UUID id) {
        FileService.FileContent content = fileService.content(id);
        MediaType mediaType = content.contentType() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(content.contentType());
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(content.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(content.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(new InputStreamResource(content.stream()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<FileResponse> delete(@PathVariable UUID id) {
        return ApiResponse.ok(fileService.delete(id));
    }

    @PostMapping("/{id}/restore")
    public ApiResponse<FileResponse> restore(@PathVariable UUID id) {
        return ApiResponse.ok(fileService.restore(id));
    }

    @PostMapping("/{id}/purge")
    public ApiResponse<Void> purge(@PathVariable UUID id) {
        fileService.purge(id);
        return ApiResponse.ok();
    }
}
