package com.astra.pm.attachment;

import com.astra.pm.common.ApiException;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.storage.StorageService;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.workspace.MembershipService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static com.astra.pm.attachment.AttachmentDtos.AttachmentDto;

/**
 * 附件业务：上传 / 下载 / 列表 / 删除。文件内容走 {@link StorageService}，元数据落 attachment 表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentService {

    private static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";
    private static final int MAX_FILENAME_LENGTH = 250;

    private final AttachmentRepository attachmentRepository;
    private final StorageService storageService;
    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final MembershipService membershipService;

    @Transactional
    public AttachmentDto upload(Long workspaceId, Long userId, MultipartFile file, Long taskId, Long projectId) {
        membershipService.requireEditable(workspaceId, userId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("请选择要上传的文件");
        }

        Long resolvedTaskId = taskId;
        Long resolvedProjectId = projectId;
        if (resolvedTaskId != null) {
            Task task = taskRepository.findByIdAndWorkspaceId(resolvedTaskId, workspaceId)
                    .orElseThrow(() -> ApiException.notFound("任务不存在"));
            if (task.isArchived()) {
                throw ApiException.badRequest("任务已归档，无法上传附件");
            }
            // 以任务所属项目为准，避免 taskId / projectId 不一致
            resolvedProjectId = task.getProjectId();
        } else if (resolvedProjectId != null) {
            projectRepository.findByIdAndWorkspaceId(resolvedProjectId, workspaceId)
                    .orElseThrow(() -> ApiException.notFound("项目不存在"));
            resolvedTaskId = null;
        } else {
            throw ApiException.badRequest("请指定 taskId 或 projectId");
        }

        String filename = normalizeFilename(file.getOriginalFilename());
        String contentType = normalizeContentType(file.getContentType());

        String storageKey;
        try (InputStream in = file.getInputStream()) {
            storageKey = storageService.store(in, filename, contentType, "ws-" + workspaceId);
        } catch (IOException e) {
            throw ApiException.badRequest("读取上传文件失败：" + e.getMessage());
        }

        Attachment attachment = new Attachment();
        attachment.setWorkspaceId(workspaceId);
        attachment.setProjectId(resolvedProjectId);
        attachment.setTaskId(resolvedTaskId);
        attachment.setUploaderId(userId);
        attachment.setFilename(filename);
        attachment.setContentType(contentType);
        attachment.setSize(file.getSize());
        attachment.setStorageKey(storageKey);
        attachment.setStorageType(storageService.type());
        return AttachmentDto.of(attachmentRepository.save(attachment));
    }

    @Transactional(readOnly = true)
    public AttachmentDto get(Long workspaceId, Long userId, Long attachmentId) {
        membershipService.require(workspaceId, userId);
        return AttachmentDto.of(requireAttachment(workspaceId, attachmentId));
    }

    @Transactional(readOnly = true)
    public List<AttachmentDto> listByTask(Long workspaceId, Long userId, Long taskId) {
        membershipService.require(workspaceId, userId);
        taskRepository.findByIdAndWorkspaceId(taskId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
        return attachmentRepository.findByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .filter(a -> workspaceId.equals(a.getWorkspaceId()))
                .map(AttachmentDto::of)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AttachmentDto> listByProject(Long workspaceId, Long userId, Long projectId) {
        membershipService.require(workspaceId, userId);
        projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("项目不存在"));
        return attachmentRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .filter(a -> workspaceId.equals(a.getWorkspaceId()))
                .map(AttachmentDto::of)
                .toList();
    }

    /**
     * 下载：X-Workspace-Id 可选（浏览器直链下载时不一定带），因此以附件自身的 workspaceId 做权限校验。
     */
    @Transactional(readOnly = true)
    public Download download(Long userId, Long attachmentId, Long headerWorkspaceId) {
        Attachment attachment = attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> ApiException.notFound("附件不存在"));
        if (headerWorkspaceId != null && !headerWorkspaceId.equals(attachment.getWorkspaceId())) {
            throw ApiException.notFound("附件不存在");
        }
        membershipService.require(attachment.getWorkspaceId(), userId);
        InputStream stream = storageService.load(attachment.getStorageKey());
        return new Download(attachment.getFilename(), attachment.getContentType(),
                attachment.getSize(), stream);
    }

    @Transactional
    public void delete(Long workspaceId, Long userId, Long attachmentId) {
        membershipService.requireEditable(workspaceId, userId);
        Attachment attachment = requireAttachment(workspaceId, attachmentId);
        String storageKey = attachment.getStorageKey();
        attachmentRepository.delete(attachment);
        try {
            storageService.delete(storageKey);
        } catch (Exception e) {
            log.warn("删除附件对象失败 {}: {}", storageKey, e.getMessage());
        }
    }

    private Attachment requireAttachment(Long workspaceId, Long attachmentId) {
        return attachmentRepository.findById(attachmentId)
                .filter(a -> workspaceId.equals(a.getWorkspaceId()))
                .orElseThrow(() -> ApiException.notFound("附件不存在"));
    }

    private String normalizeFilename(String original) {
        if (original == null || original.isBlank()) {
            return "未命名文件";
        }
        String name = original.trim();
        return name.length() > MAX_FILENAME_LENGTH
                ? name.substring(name.length() - MAX_FILENAME_LENGTH) : name;
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return DEFAULT_CONTENT_TYPE;
        }
        String type = contentType.trim();
        return type.length() > 160 ? DEFAULT_CONTENT_TYPE : type;
    }

    /** 下载所需信息：调用方负责关闭 stream。 */
    public record Download(String filename, String contentType, long size, InputStream stream) {
    }
}
