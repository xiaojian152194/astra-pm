package com.astra.pm.admin;

import com.astra.pm.activity.ActivityRepository;
import com.astra.pm.ai.AiConversation;
import com.astra.pm.ai.AiConversationRepository;
import com.astra.pm.ai.AiMessageRepository;
import com.astra.pm.ai.AiUsageRepository;
import com.astra.pm.attachment.Attachment;
import com.astra.pm.attachment.AttachmentRepository;
import com.astra.pm.common.ApiException;
import com.astra.pm.kb.KbBindingRepository;
import com.astra.pm.milestone.MilestoneRepository;
import com.astra.pm.milestone.SprintRepository;
import com.astra.pm.notification.NotificationRepository;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectMemberRepository;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.storage.StorageService;
import com.astra.pm.task.CommentRepository;
import com.astra.pm.task.LabelRepository;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.worklog.WorklogRepository;
import com.astra.pm.workspace.Membership;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.Workspace;
import com.astra.pm.workspace.WorkspaceRepository;
import com.astra.pm.workspace.WorkspaceRole;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.astra.pm.admin.AdminWorkspaceDtos.*;

/**
 * 工作区管理（仅系统管理员）：跨租户地查看 / 新建 / 修改 / 归档 / 彻底删除。
 *
 * <p>删除是硬删除，会级联清掉该工作区的项目、任务、评论、工时、附件（含存储文件）、
 * 里程碑、迭代、标签、活动、通知、知识库绑定与 AI 会话。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminWorkspaceService {

    private final AdminUserService adminUserService;
    private final WorkspaceRepository workspaceRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final CommentRepository commentRepository;
    private final WorklogRepository worklogRepository;
    private final AttachmentRepository attachmentRepository;
    private final MilestoneRepository milestoneRepository;
    private final SprintRepository sprintRepository;
    private final LabelRepository labelRepository;
    private final ActivityRepository activityRepository;
    private final NotificationRepository notificationRepository;
    private final KbBindingRepository kbBindingRepository;
    private final AiConversationRepository aiConversationRepository;
    private final AiMessageRepository aiMessageRepository;
    private final AiUsageRepository aiUsageRepository;
    private final StorageService storageService;

    @Transactional(readOnly = true)
    public List<AdminWorkspaceDto> list(Long actorId) {
        adminUserService.requireAdmin(actorId);
        List<Workspace> workspaces = workspaceRepository.findAll().stream()
                .sorted(Comparator.comparing(Workspace::getCreatedAt).reversed())
                .toList();
        List<Long> ownerIds = workspaces.stream().map(Workspace::getOwnerId).distinct().toList();
        var owners = userRepository.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return workspaces.stream()
                .map(w -> toDto(w, owners.get(w.getOwnerId())))
                .toList();
    }

    private AdminWorkspaceDto toDto(Workspace w, AppUser owner) {
        return new AdminWorkspaceDto(w.getId(), w.getName(), w.getSlug(), w.getDescription(), w.getColor(),
                w.getOwnerId(), owner == null ? null : owner.getDisplayName(),
                membershipRepository.countByWorkspaceId(w.getId()),
                projectRepository.countByWorkspaceIdAndArchivedFalse(w.getId()),
                taskRepository.countByWorkspaceIdAndArchivedFalse(w.getId()),
                w.isArchived(), w.getCreatedAt());
    }

    @Transactional
    public AdminWorkspaceDto create(Long actorId, CreateWorkspaceReq req) {
        AppUser actor = adminUserService.requireAdmin(actorId);
        Long ownerId = req.ownerId() != null ? req.ownerId() : actor.getId();
        AppUser owner = userRepository.findById(ownerId)
                .orElseThrow(() -> ApiException.notFound("指定的所有者不存在"));

        Workspace ws = new Workspace();
        ws.setName(req.name().trim());
        ws.setSlug(uniqueSlug(req.name()));
        ws.setDescription(req.description());
        ws.setColor(req.color() == null || req.color().isBlank() ? "#4F46E5" : req.color());
        ws.setOwnerId(owner.getId());
        ws = workspaceRepository.save(ws);

        Membership m = new Membership();
        m.setWorkspaceId(ws.getId());
        m.setUserId(owner.getId());
        m.setRole(WorkspaceRole.OWNER);
        membershipRepository.save(m);

        log.info("系统管理员 {} 新建工作区 {}（所有者 {}）", actorId, ws.getId(), owner.getEmail());
        return toDto(ws, owner);
    }

    @Transactional
    public AdminWorkspaceDto update(Long actorId, Long workspaceId, UpdateWorkspaceReq req) {
        adminUserService.requireAdmin(actorId);
        Workspace ws = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> ApiException.notFound("工作区不存在"));

        if (req.name() != null && !req.name().isBlank()) {
            ws.setName(req.name().trim());
        }
        if (req.description() != null) {
            ws.setDescription(req.description());
        }
        if (req.color() != null && !req.color().isBlank()) {
            ws.setColor(req.color());
        }
        if (req.archived() != null) {
            ws.setArchived(req.archived());
        }
        if (req.ownerId() != null && !req.ownerId().equals(ws.getOwnerId())) {
            transferOwner(ws, req.ownerId());
        }
        workspaceRepository.save(ws);
        AppUser owner = userRepository.findById(ws.getOwnerId()).orElse(null);
        return toDto(ws, owner);
    }

    private void transferOwner(Workspace ws, Long newOwnerId) {
        AppUser next = userRepository.findById(newOwnerId)
                .orElseThrow(() -> ApiException.notFound("指定的所有者不存在"));
        Long previous = ws.getOwnerId();
        ws.setOwnerId(next.getId());

        Membership nextMembership = membershipRepository
                .findByWorkspaceIdAndUserId(ws.getId(), next.getId())
                .orElseGet(() -> {
                    Membership m = new Membership();
                    m.setWorkspaceId(ws.getId());
                    m.setUserId(next.getId());
                    return m;
                });
        nextMembership.setRole(WorkspaceRole.OWNER);
        membershipRepository.save(nextMembership);

        membershipRepository.findByWorkspaceIdAndUserId(ws.getId(), previous)
                .filter(m -> !m.getUserId().equals(next.getId()))
                .ifPresent(m -> {
                    m.setRole(WorkspaceRole.ADMIN);
                    membershipRepository.save(m);
                });
    }

    /** 硬删除：级联清理该工作区全部业务数据 */
    @Transactional
    public void purge(Long actorId, Long workspaceId) {
        adminUserService.requireAdmin(actorId);
        Workspace ws = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> ApiException.notFound("工作区不存在"));

        List<Task> tasks = taskRepository.findByWorkspaceId(workspaceId);
        if (!tasks.isEmpty()) {
            List<Long> taskIds = tasks.stream().map(Task::getId).toList();
            commentRepository.deleteByTaskIdIn(taskIds);
            worklogRepository.deleteByTaskIdIn(taskIds);
            taskRepository.deleteAll(tasks);
        }

        List<Project> projects = projectRepository.findByWorkspaceId(workspaceId);
        if (!projects.isEmpty()) {
            List<Long> projectIds = projects.stream().map(Project::getId).toList();
            projectMemberRepository.deleteByProjectIdIn(projectIds);
            milestoneRepository.deleteByProjectIdIn(projectIds);
            sprintRepository.deleteByProjectIdIn(projectIds);
            projectRepository.deleteAll(projects);
        }

        List<Attachment> attachments = attachmentRepository.findByWorkspaceId(workspaceId);
        attachments.forEach(a -> storageService.delete(a.getStorageKey()));
        attachmentRepository.deleteByWorkspaceId(workspaceId);

        labelRepository.deleteByWorkspaceId(workspaceId);
        activityRepository.deleteByWorkspaceId(workspaceId);
        notificationRepository.deleteByWorkspaceId(workspaceId);
        kbBindingRepository.deleteByWorkspaceId(workspaceId);
        aiUsageRepository.deleteByWorkspaceId(workspaceId);

        List<AiConversation> conversations = aiConversationRepository.findByWorkspaceId(workspaceId);
        if (!conversations.isEmpty()) {
            aiMessageRepository.deleteByConversationIdIn(
                    conversations.stream().map(AiConversation::getId).toList());
            aiConversationRepository.deleteAll(conversations);
        }

        membershipRepository.deleteByWorkspaceId(workspaceId);
        workspaceRepository.delete(ws);
        log.warn("系统管理员 {} 彻底删除工作区 {}（{}）", actorId, workspaceId, ws.getName());
    }

    private String uniqueSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (base.isBlank()) {
            base = "ws";
        }
        String slug = base;
        int i = 1;
        while (workspaceRepository.existsBySlug(slug)) {
            slug = base + "-" + (++i);
        }
        return slug;
    }
}
