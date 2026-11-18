package com.astra.pm.attachment;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.astra.pm.attachment.AttachmentDtos.AttachmentDto;

/**
 * 附件接口，见 docs/api-contract.md 第 8 节。
 * 写操作需要 X-Workspace-Id；下载接口的 X-Workspace-Id 可选（直链下载场景）。
 */
@Tag(name = "附件")
@RestController
@RequiredArgsConstructor
public class AttachmentController {

    private final AttachmentService attachmentService;

    @PostMapping("/attachments")
    public ApiResponse<AttachmentDto> upload(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(attachmentService.upload(workspaceId, AuthContext.userId(), file, taskId, projectId));
    }

    @GetMapping("/attachments/{id}/download")
    public ResponseEntity<Resource> download(
            @PathVariable Long id,
            @RequestHeader(value = "X-Workspace-Id", required = false) Long workspaceId) {
        AttachmentService.Download download = attachmentService.download(AuthContext.userId(), id, workspaceId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(download.filename()))
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=0")
                .contentType(mediaType(download.contentType()))
                .contentLength(download.size())
                .body(new InputStreamResource(download.stream()));
    }

    @GetMapping("/tasks/{taskId}/attachments")
    public ApiResponse<List<AttachmentDto>> listByTask(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @PathVariable Long taskId) {
        return ApiResponse.ok(attachmentService.listByTask(workspaceId, AuthContext.userId(), taskId));
    }

    @DeleteMapping("/attachments/{id}")
    public ApiResponse<Void> delete(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @PathVariable Long id) {
        attachmentService.delete(workspaceId, AuthContext.userId(), id);
        return ApiResponse.ok();
    }

    /**
     * RFC 6266 / RFC 5987：filename 给 ASCII 兜底，filename* 给 UTF-8 原始文件名。
     */
    private String contentDisposition(String filename) {
        String name = (filename == null || filename.isBlank()) ? "attachment" : filename;
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        String ascii = name.replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "_").replace("\\", "_");
        if (ascii.isBlank()) {
            ascii = "attachment";
        }
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }

    private MediaType mediaType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(contentType);
        } catch (Exception e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
