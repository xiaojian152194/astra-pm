package com.astra.pm.project;

import com.astra.pm.common.ApiException;
import com.astra.pm.common.PageResponse;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.task.TaskStatus;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.MembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.astra.pm.project.ProjectDtos.*;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private static final List<TaskStatus> CLOSED = List.of(TaskStatus.DONE, TaskStatus.CANCELLED);
    private static final String DEFAULT_COLOR = "#4F46E5";

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final MembershipService membershipService;

    @Transactional(readOnly = true)
    public PageResponse<ProjectDto> page(Long wsId, Long userId, String keyword, String status, int page, int size) {
        membershipService.require(wsId, userId);
        int safePage = Math.max(page, 0);
        int safeSize = clamp(size);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        ProjectStatus st = parseStatusOrNull(status);

        // ProjectRepository 没有 JpaSpecificationExecutor，带筛选条件时先全量取回再内存分页
        if (kw.isEmpty() && st == null) {
            Page<Project> result = projectRepository.findByWorkspaceIdAndArchivedFalse(wsId,
                    PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
            Map<Long, AppUser> owners = ownersOf(result.getContent());
            return PageResponse.of(result, p -> toDto(p, owners));
        }

        List<Project> filtered = projectRepository.findByWorkspaceIdAndArchivedFalseOrderByCreatedAtDesc(wsId).stream()
                .filter(p -> st == null || p.getStatus() == st)
                .filter(p -> kw.isEmpty() || matches(p, kw))
                .toList();
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        List<Project> slice = filtered.subList(from, to);
        Map<Long, AppUser> owners = ownersOf(slice);
        List<ProjectDto> items = slice.stream().map(p -> toDto(p, owners)).toList();
        return PageResponse.of(items, filtered.size(), safePage, safeSize);
    }

    private boolean matches(Project p, String keyword) {
        return p.getName().toLowerCase(Locale.ROOT).contains(keyword)
                || (p.getProjectKey() != null && p.getProjectKey().toLowerCase(Locale.ROOT).contains(keyword));
    }

    @Transactional
    public ProjectDto create(Long wsId, Long actorId, CreateProjectReq req) {
        membershipService.requirePlanner(wsId, actorId);
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty()) {
            throw ApiException.badRequest("项目名称不能为空");
        }
        if (req.startDate() != null && req.dueDate() != null && req.dueDate().isBefore(req.startDate())) {
            throw ApiException.badRequest("截止日期不能早于开始日期");
        }
        Project p = new Project();
        p.setWorkspaceId(wsId);
        p.setName(name);
        p.setProjectKey(resolveKey(wsId, name, req.projectKey()));
        p.setDescription(req.description());
        p.setColor(req.color() == null || req.color().isBlank() ? DEFAULT_COLOR : req.color().trim());
        p.setStatus(ProjectStatus.ACTIVE);
        p.setOwnerId(actorId);
        p.setStartDate(req.startDate());
        p.setDueDate(req.dueDate());
        p.setLastActivityAt(Instant.now());
        p = projectRepository.save(p);

        // 创建者即为项目负责人（LEAD）
        saveMember(p.getId(), actorId, ProjectRole.LEAD);
        if (req.memberIds() != null) {
            for (Long uid : new LinkedHashSet<>(req.memberIds())) {
                if (uid == null || uid.equals(actorId)) {
                    continue;
                }
                if (membershipRepository.findByWorkspaceIdAndUserId(wsId, uid).isEmpty()) {
                    continue; // 只接受工作区内的成员
                }
                saveMember(p.getId(), uid, ProjectRole.MEMBER);
            }
        }
        return toDto(p);
    }

    @Transactional(readOnly = true)
    public ProjectDetail detail(Long wsId, Long userId, Long projectId) {
        membershipService.require(wsId, userId);
        Project p = getProject(wsId, projectId);
        return new ProjectDetail(toDto(p), buildMembers(p), stats(p, userId));
    }

    @Transactional
    public ProjectDto update(Long wsId, Long actorId, Long projectId, UpdateProjectReq req) {
        membershipService.requirePlanner(wsId, actorId);
        Project p = getProject(wsId, projectId);
        if (req.name() != null && !req.name().isBlank()) {
            p.setName(req.name().trim());
        }
        if (req.description() != null) {
            p.setDescription(req.description());
        }
        if (req.status() != null && !req.status().isBlank()) {
            p.setStatus(parseStatus(req.status(), p.getStatus()));
        }
        if (req.color() != null && !req.color().isBlank()) {
            p.setColor(req.color().trim());
        }
        if (req.startDate() != null) {
            p.setStartDate(req.startDate());
        }
        if (req.dueDate() != null) {
            p.setDueDate(req.dueDate());
        }
        if (p.getStartDate() != null && p.getDueDate() != null && p.getDueDate().isBefore(p.getStartDate())) {
            throw ApiException.badRequest("截止日期不能早于开始日期");
        }
        p.setLastActivityAt(Instant.now());
        return toDto(projectRepository.save(p));
    }

    @Transactional
    public void delete(Long wsId, Long actorId, Long projectId) {
        membershipService.requirePlanner(wsId, actorId);
        Project p = getProject(wsId, projectId);
        p.setArchived(true);
        p.setLastActivityAt(Instant.now());
        projectRepository.save(p);
    }

    @Transactional(readOnly = true)
    public List<ProjectMemberDto> members(Long wsId, Long userId, Long projectId) {
        membershipService.require(wsId, userId);
        return buildMembers(getProject(wsId, projectId));
    }

    @Transactional
    public ProjectMemberDto addMember(Long wsId, Long actorId, Long projectId, AddMemberReq req) {
        membershipService.requirePlanner(wsId, actorId);
        Project p = getProject(wsId, projectId);
        AppUser user = userRepository.findById(req.userId())
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        if (membershipRepository.findByWorkspaceIdAndUserId(wsId, user.getId()).isEmpty()) {
            throw ApiException.badRequest("该用户不是工作区成员");
        }
        ProjectRole role = parseProjectRole(req.role(), ProjectRole.MEMBER);
        saveMember(p.getId(), user.getId(), role);
        long taskCount = taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(p.getId()).stream()
                .filter(t -> user.getId().equals(t.getAssigneeId()))
                .count();
        return new ProjectMemberDto(user.getId(), user.getDisplayName(), user.getEmail(), user.getAvatarColor(),
                role.name(), taskCount);
    }

    @Transactional
    public void removeMember(Long wsId, Long actorId, Long projectId, Long targetUserId) {
        membershipService.requirePlanner(wsId, actorId);
        Project p = getProject(wsId, projectId);
        if (p.getOwnerId().equals(targetUserId)) {
            throw ApiException.badRequest("不能移除项目负责人");
        }
        projectMemberRepository.deleteByProjectIdAndUserId(projectId, targetUserId);
    }

    private void saveMember(Long projectId, Long userId, ProjectRole role) {
        ProjectMember m = projectMemberRepository.findByProjectIdAndUserId(projectId, userId)
                .orElseGet(ProjectMember::new);
        m.setProjectId(projectId);
        m.setUserId(userId);
        m.setRole(role);
        projectMemberRepository.save(m);
    }

    private List<ProjectMemberDto> buildMembers(Project project) {
        List<ProjectMember> members = projectMemberRepository.findByProjectId(project.getId());
        if (members.isEmpty()) {
            return List.of();
        }
        Map<Long, AppUser> users = userRepository.findAllById(
                        members.stream().map(ProjectMember::getUserId).toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        Map<Long, Long> taskCounts = taskRepository
                .findByProjectIdAndArchivedFalseOrderByBoardRankAsc(project.getId()).stream()
                .filter(t -> t.getAssigneeId() != null)
                .collect(Collectors.groupingBy(Task::getAssigneeId, Collectors.counting()));
        return members.stream()
                .filter(m -> users.containsKey(m.getUserId()))
                .map(m -> {
                    AppUser u = users.get(m.getUserId());
                    return new ProjectMemberDto(u.getId(), u.getDisplayName(), u.getEmail(), u.getAvatarColor(),
                            m.getRole().name(), taskCounts.getOrDefault(u.getId(), 0L));
                })
                .sorted(Comparator.comparingInt((ProjectMemberDto m) -> roleRank(m.role())).reversed()
                        .thenComparing(ProjectMemberDto::displayName))
                .toList();
    }

    private int roleRank(String role) {
        try {
            return switch (ProjectRole.valueOf(role)) {
                case LEAD -> 3;
                case MEMBER -> 2;
                case VIEWER -> 1;
            };
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private ProjectStats stats(Project project, Long userId) {
        long total = taskRepository.countByProjectIdAndArchivedFalse(project.getId());
        long done = taskRepository.countByProjectIdAndStatusAndArchivedFalse(project.getId(), TaskStatus.DONE);
        long inProgress = taskRepository.countByProjectIdAndStatusAndArchivedFalse(project.getId(),
                TaskStatus.IN_PROGRESS);
        long todo = taskRepository.countByProjectIdAndStatusAndArchivedFalse(project.getId(), TaskStatus.TODO);
        long overdue = taskRepository.count((root, query, cb) -> cb.and(
                cb.equal(root.get("projectId"), project.getId()),
                cb.equal(root.get("archived"), false),
                cb.lessThan(root.<LocalDate>get("dueDate"), LocalDate.now()),
                cb.not(root.<TaskStatus>get("status").in(CLOSED))));
        long myOpen = taskRepository.count((root, query, cb) -> cb.and(
                cb.equal(root.get("projectId"), project.getId()),
                cb.equal(root.get("assigneeId"), userId),
                cb.equal(root.get("archived"), false),
                cb.not(root.<TaskStatus>get("status").in(CLOSED))));
        return new ProjectStats(total, done, inProgress, overdue, todo, progress(done, total), myOpen);
    }

    public ProjectDto toDto(Project p) {
        return toDto(p, ownersOf(List.of(p)));
    }

    private ProjectDto toDto(Project p, Map<Long, AppUser> owners) {
        AppUser owner = p.getOwnerId() == null ? null : owners.get(p.getOwnerId());
        long total = taskRepository.countByProjectIdAndArchivedFalse(p.getId());
        long done = taskRepository.countByProjectIdAndStatusAndArchivedFalse(p.getId(), TaskStatus.DONE);
        long memberCount = projectMemberRepository.findByProjectId(p.getId()).size();
        return new ProjectDto(p.getId(), p.getWorkspaceId(), p.getName(), p.getProjectKey(), p.getDescription(),
                p.getStatus() == null ? null : p.getStatus().name(), p.getColor(), p.getOwnerId(),
                owner == null ? null : owner.getDisplayName(), p.getStartDate(), p.getDueDate(),
                total, done, progress(done, total), memberCount, p.getCreatedAt());
    }

    private Map<Long, AppUser> ownersOf(Collection<Project> projects) {
        List<Long> ids = projects.stream().map(Project::getOwnerId).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
    }

    private int progress(long done, long total) {
        return total <= 0 ? 0 : (int) Math.round(done * 100.0 / total);
    }

    private int clamp(int size) {
        return Math.min(Math.max(size, 1), 100);
    }

    public Project getProject(Long wsId, Long projectId) {
        return projectRepository.findByIdAndWorkspaceId(projectId, wsId)
                .filter(p -> !p.isArchived())
                .orElseThrow(() -> ApiException.notFound("项目不存在"));
    }

    private String resolveKey(Long wsId, String name, String requested) {
        if (requested != null && !requested.isBlank()) {
            String key = requested.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
            if (key.length() < 2 || key.length() > 10) {
                throw ApiException.badRequest("项目标识需为 2-10 位字母或数字");
            }
            if (projectRepository.existsByWorkspaceIdAndProjectKey(wsId, key)) {
                throw ApiException.conflict("项目标识已被占用：" + key);
            }
            return key;
        }
        return generateKey(wsId, name);
    }

    /**
     * 名称首字母生成 2-6 位大写标识；中文名取不到字母时用 P 补足，冲突追加数字。
     */
    private String generateKey(Long wsId, String name) {
        String base = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (base.isEmpty()) {
            base = "P";
        }
        if (base.length() > 6) {
            base = base.substring(0, 6);
        }
        if (base.length() < 2) {
            base = base + "P";
        }
        String key = base;
        int i = 1;
        while (projectRepository.existsByWorkspaceIdAndProjectKey(wsId, key)) {
            String suffix = String.valueOf(++i);
            int keep = Math.max(1, 6 - suffix.length());
            key = base.substring(0, Math.min(base.length(), keep)) + suffix;
        }
        return key;
    }

    private ProjectStatus parseStatusOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ProjectStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("未知项目状态：" + raw);
        }
    }

    private ProjectStatus parseStatus(String raw, ProjectStatus fallback) {
        ProjectStatus status = parseStatusOrNull(raw);
        return status == null ? fallback : status;
    }

    private ProjectRole parseProjectRole(String raw, ProjectRole fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return ProjectRole.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("未知项目角色：" + raw);
        }
    }
}
