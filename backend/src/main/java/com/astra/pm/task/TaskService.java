package com.astra.pm.task;

import com.astra.pm.activity.ActivityService;
import com.astra.pm.attachment.Attachment;
import com.astra.pm.attachment.AttachmentRepository;
import com.astra.pm.common.ApiException;
import com.astra.pm.common.PageResponse;
import com.astra.pm.milestone.Milestone;
import com.astra.pm.milestone.MilestoneRepository;
import com.astra.pm.notification.NotificationService;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.MembershipService;
import com.astra.pm.worklog.Worklog;
import com.astra.pm.worklog.WorklogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.astra.pm.task.TaskDtos.*;

@Service
@RequiredArgsConstructor
public class TaskService {

    /** 看板列顺序：CANCELLED 不入看板 */
    private static final List<TaskStatus> BOARD_STATUSES = List.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS,
            TaskStatus.REVIEW, TaskStatus.DONE);
    private static final String DEFAULT_LABEL_COLOR = "#64748B";

    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final CommentRepository commentRepository;
    private final LabelRepository labelRepository;
    private final WorklogRepository worklogRepository;
    private final AttachmentRepository attachmentRepository;
    private final MilestoneRepository milestoneRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final MembershipService membershipService;
    private final ActivityService activityService;
    private final NotificationService notificationService;
    private final CommentService commentService;

    // ---------------------------------------------------------------- 列表

    @Transactional(readOnly = true)
    public PageResponse<TaskDto> pageByProject(Long wsId, Long userId, Long projectId, String status,
                                               Long assigneeId, String priority, String type, String keyword,
                                               int page, int size) {
        membershipService.require(wsId, userId);
        Project project = getProject(wsId, projectId);
        Specification<Task> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("projectId"), projectId),
                cb.equal(root.get("archived"), false));
        TaskStatus st = parseStatusOrNull(status);
        if (st != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), st));
        }
        if (assigneeId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("assigneeId"), assigneeId));
        }
        TaskPriority pr = parsePriorityOrNull(priority);
        if (pr != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("priority"), pr));
        }
        TaskType tp = parseTypeOrNull(type);
        if (tp != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("type"), tp));
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, q, cb) -> cb.or(
                    cb.like(cb.lower(root.<String>get("title")), kw),
                    cb.like(cb.lower(root.<String>get("taskKey")), kw)));
        }
        Pageable pageable = PageRequest.of(Math.max(page, 0), clamp(size),
                Sort.by(Sort.Order.asc("boardRank"), Sort.Order.asc("createdAt")));
        Page<Task> result = taskRepository.findAll(spec, pageable);
        Map<Long, AppUser> users = usersOf(result.getContent());
        return PageResponse.of(result, task -> toDto(task, project, users));
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskDto> pageCross(Long wsId, Long userId, Long projectId, Boolean mine, String status,
                                           int page, int size) {
        membershipService.require(wsId, userId);
        Long assignee = Boolean.TRUE.equals(mine) ? userId : null;
        TaskStatus st = parseStatusOrNull(status);
        Specification<Task> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("workspaceId"), wsId),
                cb.equal(root.get("archived"), false));
        if (projectId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("projectId"), projectId));
        }
        if (assignee != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("assigneeId"), assignee));
        }
        if (st != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), st));
        }
        Pageable pageable = PageRequest.of(Math.max(page, 0), clamp(size),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Task> result = taskRepository.findAll(spec, pageable);
        Set<Long> projectIds = result.getContent().stream().map(Task::getProjectId).collect(Collectors.toSet());
        Map<Long, Project> projects = projectIds.isEmpty() ? Map.of()
                : projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, Function.identity()));
        Map<Long, AppUser> users = usersOf(result.getContent());
        return PageResponse.of(result, task -> toDto(task, projects.get(task.getProjectId()), users));
    }

    // ---------------------------------------------------------------- 增删改

    @Transactional
    public TaskDto create(Long wsId, Long actorId, Long projectId, CreateTaskReq req) {
        membershipService.requireEditable(wsId, actorId);
        Project project = getProject(wsId, projectId);
        String title = req.title() == null ? "" : req.title().trim();
        if (title.isEmpty()) {
            throw ApiException.badRequest("任务标题不能为空");
        }
        if (req.parentId() != null) {
            Task parent = getTask(wsId, req.parentId());
            if (!parent.getProjectId().equals(projectId)) {
                throw ApiException.badRequest("父任务不属于该项目");
            }
        }
        if (req.assigneeId() != null) {
            requireWorkspaceMember(wsId, req.assigneeId());
        }
        TaskStatus status = parseStatus(req.status(), TaskStatus.TODO);
        TaskPriority priority = parsePriority(req.priority(), TaskPriority.MEDIUM);
        TaskType type = parseType(req.type(), TaskType.TASK);
        if (req.startDate() != null && req.dueDate() != null && req.dueDate().isBefore(req.startDate())) {
            throw ApiException.badRequest("截止日期不能早于开始日期");
        }
        String projectKey = project.getProjectKey();

        // taskSeq 原子自增取号 → PROJKEY-12
        projectRepository.bumpTaskSeq(projectId);
        Long seq = projectRepository.currentTaskSeq(projectId);

        Task task = new Task();
        task.setWorkspaceId(wsId);
        task.setProjectId(projectId);
        task.setParentId(req.parentId());
        task.setTaskKey(projectKey + "-" + (seq == null ? 1L : seq));
        task.setTitle(title);
        task.setDescription(req.description());
        task.setStatus(status);
        task.setPriority(priority);
        task.setType(type);
        task.setAssigneeId(req.assigneeId());
        task.setReporterId(actorId);
        task.setSprintId(req.sprintId());
        task.setMilestoneId(req.milestoneId());
        task.setStartDate(req.startDate());
        task.setDueDate(req.dueDate());
        task.setEstimateHours(req.estimateHours());
        task.setBoardRank(nextBoardRank(projectId, status));
        task.setLabels(resolveLabels(wsId, req.labelIds()));
        Instant now = Instant.now();
        task.setLastActivityAt(now);
        if (status == TaskStatus.DONE) {
            task.setCompletedAt(now);
        }
        task = taskRepository.save(task);

        activityService.record(wsId, projectId, task.getId(), actorId, "TASK_CREATED",
                "创建了任务「" + task.getTitle() + "」",
                Map.<String, Object>of("taskKey", task.getTaskKey(), "status", status.name()));
        notifyAssigned(wsId, task, actorId, task.getAssigneeId());
        touchProject(projectId);
        return toDto(task);
    }

    @Transactional
    public TaskDto update(Long wsId, Long actorId, Long taskId, UpdateTaskReq req) {
        membershipService.requireEditable(wsId, actorId);
        Task task = getTask(wsId, taskId);
        TaskStatus oldStatus = task.getStatus();
        Long oldAssignee = task.getAssigneeId();

        if (req.title() != null && !req.title().isBlank()) {
            task.setTitle(req.title().trim());
        }
        if (req.description() != null) {
            task.setDescription(req.description());
        }
        if (req.priority() != null) {
            task.setPriority(parsePriority(req.priority(), task.getPriority()));
        }
        if (req.type() != null) {
            task.setType(parseType(req.type(), task.getType()));
        }
        if (req.sprintId() != null) {
            task.setSprintId(req.sprintId());
        }
        if (req.milestoneId() != null) {
            task.setMilestoneId(req.milestoneId());
        }
        if (req.startDate() != null) {
            task.setStartDate(req.startDate());
        }
        if (req.dueDate() != null) {
            task.setDueDate(req.dueDate());
        }
        if (req.estimateHours() != null) {
            task.setEstimateHours(req.estimateHours().max(BigDecimal.ZERO));
        }
        if (req.parentId() != null) {
            if (req.parentId().equals(taskId)) {
                throw ApiException.badRequest("任务不能作为自己的父任务");
            }
            Task parent = getTask(wsId, req.parentId());
            if (!parent.getProjectId().equals(task.getProjectId())) {
                throw ApiException.badRequest("父任务不属于该项目");
            }
            task.setParentId(req.parentId());
        }
        if (req.assigneeId() != null) {
            requireWorkspaceMember(wsId, req.assigneeId());
            task.setAssigneeId(req.assigneeId());
        }
        if (req.labelIds() != null) {
            task.setLabels(resolveLabels(wsId, req.labelIds()));
        }
        if (task.getStartDate() != null && task.getDueDate() != null
                && task.getDueDate().isBefore(task.getStartDate())) {
            throw ApiException.badRequest("截止日期不能早于开始日期");
        }

        Integer explicitRank = req.boardRank();
        TaskStatus newStatus = parseStatus(req.status(), oldStatus);
        boolean statusChanged = newStatus != oldStatus;
        if (statusChanged) {
            applyStatus(task, newStatus, explicitRank == null);
            renumberColumn(task.getProjectId(), oldStatus);
        }
        if (explicitRank != null) {
            reindexColumn(task, newStatus, explicitRank);
        }
        task.setLastActivityAt(Instant.now());
        Task saved = taskRepository.save(task);

        if (statusChanged) {
            activityService.record(wsId, task.getProjectId(), saved.getId(), actorId, "TASK_STATUS_CHANGED",
                    "将任务「" + saved.getTitle() + "」从 " + oldStatus.name() + " 改为 " + newStatus.name(),
                    Map.<String, Object>of("from", oldStatus.name(), "to", newStatus.name()));
        }
        boolean assigneeChanged = req.assigneeId() != null && !req.assigneeId().equals(oldAssignee);
        if (assigneeChanged) {
            String assigneeName = userRepository.findById(req.assigneeId())
                    .map(AppUser::getDisplayName).orElse(null);
            activityService.record(wsId, task.getProjectId(), saved.getId(), actorId, "TASK_UPDATED",
                    "把任务「" + saved.getTitle() + "」指派给 " + (assigneeName == null ? "某人" : assigneeName),
                    Map.<String, Object>of("assigneeId", req.assigneeId()));
            notifyAssigned(wsId, saved, actorId, req.assigneeId());
        }
        if (!statusChanged && !assigneeChanged) {
            activityService.record(wsId, task.getProjectId(), saved.getId(), actorId, "TASK_UPDATED",
                    "更新了任务「" + saved.getTitle() + "」", null);
        }
        touchProject(task.getProjectId());
        return toDto(saved);
    }

    @Transactional
    public TaskDto changeStatus(Long wsId, Long actorId, Long taskId, StatusReq req) {
        membershipService.requireEditable(wsId, actorId);
        Task task = getTask(wsId, taskId);
        TaskStatus oldStatus = task.getStatus();
        TaskStatus newStatus = parseStatus(req.status(), oldStatus);
        boolean statusChanged = newStatus != oldStatus;
        if (!statusChanged && req.boardRank() == null) {
            return toDto(task);
        }
        if (statusChanged) {
            applyStatus(task, newStatus, req.boardRank() == null);
            renumberColumn(task.getProjectId(), oldStatus);
        }
        if (req.boardRank() != null) {
            reindexColumn(task, newStatus, req.boardRank());
        }
        task.setLastActivityAt(Instant.now());
        Task saved = taskRepository.save(task);
        if (statusChanged) {
            activityService.record(wsId, task.getProjectId(), saved.getId(), actorId, "TASK_STATUS_CHANGED",
                    "将任务「" + saved.getTitle() + "」从 " + oldStatus.name() + " 改为 " + newStatus.name(),
                    Map.<String, Object>of("from", oldStatus.name(), "to", newStatus.name()));
        }
        touchProject(task.getProjectId());
        return toDto(saved);
    }

    /** 看板拖拽：可跨列改状态，同列内按 boardRank 重排该列（重写 0..n-1） */
    @Transactional
    public TaskDto move(Long wsId, Long actorId, Long taskId, MoveTaskReq req) {
        membershipService.requireEditable(wsId, actorId);
        Task task = getTask(wsId, taskId);
        TaskStatus oldStatus = task.getStatus();
        TaskStatus newStatus = parseStatus(req.status(), oldStatus);
        boolean statusChanged = newStatus != oldStatus;
        int targetIndex = req.boardRank() == null ? Integer.MAX_VALUE : req.boardRank();
        if (statusChanged) {
            applyStatus(task, newStatus, false);
            renumberColumn(task.getProjectId(), oldStatus);
        }
        reindexColumn(task, newStatus, targetIndex);
        task.setLastActivityAt(Instant.now());
        Task saved = taskRepository.save(task);
        if (statusChanged) {
            activityService.record(wsId, task.getProjectId(), saved.getId(), actorId, "TASK_STATUS_CHANGED",
                    "将任务「" + saved.getTitle() + "」从 " + oldStatus.name() + " 改为 " + newStatus.name(),
                    Map.<String, Object>of("from", oldStatus.name(), "to", newStatus.name()));
        }
        touchProject(task.getProjectId());
        return toDto(saved);
    }

    @Transactional
    public void delete(Long wsId, Long actorId, Long taskId) {
        membershipService.requireEditable(wsId, actorId);
        Task task = getTask(wsId, taskId);
        task.setArchived(true);
        task.setLastActivityAt(Instant.now());
        taskRepository.save(task);
        touchProject(task.getProjectId());
    }

    // ---------------------------------------------------------------- 详情 / 看板 / 甘特

    @Transactional(readOnly = true)
    public TaskDetail detail(Long wsId, Long userId, Long taskId) {
        membershipService.require(wsId, userId);
        Task task = getTask(wsId, taskId);
        Project project = projectRepository.findById(task.getProjectId()).orElse(null);

        List<Task> childEntities = taskRepository.findByParentIdOrderByCreatedAtAsc(taskId).stream()
                .filter(child -> !child.isArchived())
                .toList();
        Map<Long, AppUser> childUsers = usersOf(childEntities);
        List<TaskDto> children = childEntities.stream()
                .map(child -> toDto(child, project, childUsers))
                .toList();

        List<CommentDto> comments = commentService.listForTask(taskId);
        List<AttachmentDto> attachments = attachmentRepository.findByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .map(this::toAttachmentDto)
                .toList();

        List<Worklog> worklogs = worklogRepository.findByTaskIdOrderByWorkDateDesc(taskId);
        Map<Long, AppUser> users = new HashMap<>(usersOf(List.of(task)));
        users.putAll(usersById(worklogs.stream().map(Worklog::getUserId).distinct().toList()));
        List<WorklogDto> worklogDtos = worklogs.stream()
                .map(w -> new WorklogDto(w.getId(), w.getTaskId(), task.getTaskKey(), task.getTitle(),
                        w.getUserId(), nameOf(users, w.getUserId()), colorOf(users, w.getUserId()),
                        w.getHours(), w.getWorkDate(), w.getNote()))
                .toList();

        return new TaskDetail(toDto(task, project, users), children, comments, attachments, worklogDtos,
                activityService.recentForTask(taskId));
    }

    @Transactional(readOnly = true)
    public BoardRes board(Long wsId, Long userId, Long projectId) {
        membershipService.require(wsId, userId);
        Project project = getProject(wsId, projectId);
        List<Task> tasks = taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId);
        Map<Long, AppUser> users = usersOf(tasks);
        List<BoardColumn> columns = new ArrayList<>();
        for (TaskStatus status : BOARD_STATUSES) {
            List<Task> columnTasks = tasks.stream()
                    .filter(t -> t.getStatus() == status)
                    .sorted(Comparator.comparing(Task::getBoardRank))
                    .toList();
            columns.add(new BoardColumn(status.name(), columnTasks.size(),
                    columnTasks.stream().map(t -> toDto(t, project, users)).toList()));
        }
        return new BoardRes(columns);
    }

    @Transactional(readOnly = true)
    public GanttRes gantt(Long wsId, Long userId, Long projectId) {
        membershipService.require(wsId, userId);
        getProject(wsId, projectId);
        List<Task> tasks = taskRepository.findGanttTasks(projectId);
        Map<Long, AppUser> users = usersOf(tasks);
        List<GanttTask> items = tasks.stream()
                .map(t -> new GanttTask(t.getId(), t.getTaskKey(), t.getTitle(), t.getStatus().name(),
                        nameOf(users, t.getAssigneeId()), t.getStartDate(), t.getDueDate(), progressOf(t)))
                .toList();
        List<Milestone> milestones = milestoneRepository.findByProjectIdOrderByDueDateAsc(projectId);
        List<GanttMilestone> milestoneDtos = milestones.stream()
                .map(m -> new GanttMilestone(m.getId(), m.getName(), m.getDueDate(), m.getStatus()))
                .toList();
        return new GanttRes(items, milestoneDtos);
    }

    // ---------------------------------------------------------------- 标签

    @Transactional(readOnly = true)
    public List<LabelDto> labels(Long wsId, Long userId) {
        membershipService.require(wsId, userId);
        return labelRepository.findByWorkspaceIdOrderByNameAsc(wsId).stream()
                .map(l -> new LabelDto(l.getId(), l.getName(), l.getColor()))
                .toList();
    }

    @Transactional
    public LabelDto createLabel(Long wsId, Long userId, CreateLabelReq req) {
        membershipService.requireEditable(wsId, userId);
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty()) {
            throw ApiException.badRequest("标签名称不能为空");
        }
        if (labelRepository.findByWorkspaceIdAndName(wsId, name).isPresent()) {
            throw ApiException.conflict("标签已存在：" + name);
        }
        Label label = new Label();
        label.setWorkspaceId(wsId);
        label.setName(name);
        label.setColor(req.color() == null || req.color().isBlank() ? DEFAULT_LABEL_COLOR : req.color().trim());
        label = labelRepository.save(label);
        return new LabelDto(label.getId(), label.getName(), label.getColor());
    }

    @Transactional
    public LabelDto updateLabel(Long wsId, Long userId, Long labelId, UpdateLabelReq req) {
        membershipService.requireEditable(wsId, userId);
        Label label = getLabel(wsId, labelId);
        if (req.name() != null && !req.name().isBlank()) {
            String name = req.name().trim();
            labelRepository.findByWorkspaceIdAndName(wsId, name)
                    .filter(other -> !other.getId().equals(labelId))
                    .ifPresent(other -> {
                        throw ApiException.conflict("标签已存在：" + name);
                    });
            label.setName(name);
        }
        if (req.color() != null && !req.color().isBlank()) {
            label.setColor(req.color().trim());
        }
        label = labelRepository.save(label);
        return new LabelDto(label.getId(), label.getName(), label.getColor());
    }

    @Transactional
    public void deleteLabel(Long wsId, Long userId, Long labelId) {
        membershipService.requireEditable(wsId, userId);
        Label label = getLabel(wsId, labelId);
        // 先解除任务关联，避免 task_label 外键约束导致删除失败
        List<Task> tagged = taskRepository.findAll((root, query, cb) -> {
            query.distinct(true);
            return cb.equal(root.join("labels").get("id"), labelId);
        });
        for (Task task : tagged) {
            task.getLabels().removeIf(l -> l.getId().equals(labelId));
        }
        labelRepository.delete(label);
    }

    // ---------------------------------------------------------------- 内部工具

    private void applyStatus(Task task, TaskStatus newStatus, boolean appendToColumnEnd) {
        TaskStatus oldStatus = task.getStatus();
        task.setStatus(newStatus);
        Instant now = Instant.now();
        if (newStatus == TaskStatus.DONE) {
            if (task.getCompletedAt() == null) {
                task.setCompletedAt(now);
            }
        } else {
            task.setCompletedAt(null);
        }
        if (appendToColumnEnd && newStatus != oldStatus) {
            task.setBoardRank(nextBoardRank(task.getProjectId(), newStatus));
        }
        task.setLastActivityAt(now);
    }

    /** 新建任务放到目标列列尾 */
    private int nextBoardRank(Long projectId, TaskStatus status) {
        return taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId).stream()
                .filter(t -> t.getStatus() == status)
                .map(Task::getBoardRank)
                .filter(Objects::nonNull)
                .max(Integer::compareTo)
                .orElse(-1) + 1;
    }

    /** 同列重排：把该列任务按顺序重写 boardRank 0..n-1 */
    private void reindexColumn(Task moving, TaskStatus status, int targetIndex) {
        List<Task> column = new ArrayList<>(taskRepository
                .findByProjectIdAndArchivedFalseOrderByBoardRankAsc(moving.getProjectId()).stream()
                .filter(t -> t.getStatus() == status && !t.getId().equals(moving.getId()))
                .toList());
        int index = Math.max(0, Math.min(targetIndex, column.size()));
        column.add(index, moving);
        for (int i = 0; i < column.size(); i++) {
            column.get(i).setBoardRank(i);
        }
    }

    private void renumberColumn(Long projectId, TaskStatus status) {
        List<Task> column = taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId).stream()
                .filter(t -> t.getStatus() == status)
                .sorted(Comparator.comparing(Task::getBoardRank))
                .toList();
        for (int i = 0; i < column.size(); i++) {
            column.get(i).setBoardRank(i);
        }
    }

    private Set<Label> resolveLabels(Long wsId, List<Long> labelIds) {
        if (labelIds == null || labelIds.isEmpty()) {
            return new LinkedHashSet<>();
        }
        List<Long> ids = labelIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return new LinkedHashSet<>();
        }
        List<Label> labels = labelRepository.findAllById(ids);
        for (Label label : labels) {
            if (!wsId.equals(label.getWorkspaceId())) {
                throw ApiException.badRequest("标签不属于当前工作区");
            }
        }
        return new LinkedHashSet<>(labels);
    }

    private void requireWorkspaceMember(Long wsId, Long userId) {
        if (membershipRepository.findByWorkspaceIdAndUserId(wsId, userId).isEmpty()) {
            throw ApiException.badRequest("指派对象不是工作区成员");
        }
    }

    private void notifyAssigned(Long wsId, Task task, Long actorId, Long assigneeId) {
        if (assigneeId == null || assigneeId.equals(actorId)) {
            return;
        }
        notificationService.notify(wsId, assigneeId, "TASK_ASSIGNED",
                "你被指派了任务「" + task.getTitle() + "」", task.getTaskKey(),
                "/projects/" + task.getProjectId() + "/tasks/" + task.getId());
    }

    private void touchProject(Long projectId) {
        projectRepository.findById(projectId).ifPresent(project -> {
            project.setLastActivityAt(Instant.now());
            projectRepository.save(project);
        });
    }

    private AttachmentDto toAttachmentDto(Attachment attachment) {
        return new AttachmentDto(attachment.getId(), attachment.getFilename(), attachment.getContentType(),
                attachment.getSize(), "/api/attachments/" + attachment.getId() + "/download",
                attachment.getCreatedAt());
    }

    private TaskDto toDto(Task task) {
        Project project = projectRepository.findById(task.getProjectId()).orElse(null);
        return toDto(task, project, usersOf(List.of(task)));
    }

    private TaskDto toDto(Task task, Project project, Map<Long, AppUser> users) {
        List<LabelDto> labels = task.getLabels().stream()
                .sorted(Comparator.comparing(Label::getName))
                .map(l -> new LabelDto(l.getId(), l.getName(), l.getColor()))
                .toList();
        long childCount = taskRepository.findByParentIdOrderByCreatedAtAsc(task.getId()).stream()
                .filter(child -> !child.isArchived())
                .count();
        long commentCount = commentRepository.countByTaskId(task.getId());
        BigDecimal spent = worklogRepository.sumHoursByTask(task.getId());
        return new TaskDto(task.getId(), task.getTaskKey(), task.getProjectId(),
                project == null ? null : project.getName(), task.getParentId(), task.getTitle(),
                task.getDescription(), task.getStatus().name(), task.getPriority().name(), task.getType().name(),
                task.getAssigneeId(), nameOf(users, task.getAssigneeId()),
                colorOf(users, task.getAssigneeId()), task.getReporterId(),
                nameOf(users, task.getReporterId()), task.getSprintId(), task.getMilestoneId(),
                task.getStartDate(), task.getDueDate(), task.getEstimateHours(),
                spent == null ? BigDecimal.ZERO : spent, task.getBoardRank(), labels,
                childCount, commentCount, task.getCreatedAt(), task.getUpdatedAt(), task.getCompletedAt());
    }

    private Map<Long, AppUser> usersOf(Collection<Task> tasks) {
        List<Long> ids = tasks.stream()
                .flatMap(t -> Stream.of(t.getAssigneeId(), t.getReporterId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return usersById(ids);
    }

    private Map<Long, AppUser> usersById(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
    }

    private String nameOf(Map<Long, AppUser> users, Long userId) {
        AppUser user = userId == null ? null : users.get(userId);
        return user == null ? null : user.getDisplayName();
    }

    private String colorOf(Map<Long, AppUser> users, Long userId) {
        AppUser user = userId == null ? null : users.get(userId);
        return user == null ? null : user.getAvatarColor();
    }

    private int progressOf(Task task) {
        return switch (task.getStatus()) {
            case DONE -> 100;
            case REVIEW -> 80;
            case IN_PROGRESS -> 50;
            case TODO, CANCELLED -> 0;
        };
    }

    private int clamp(int size) {
        return Math.min(Math.max(size, 1), 100);
    }

    private Task getTask(Long wsId, Long taskId) {
        return taskRepository.findByIdAndWorkspaceId(taskId, wsId)
                .filter(t -> !t.isArchived())
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
    }

    private Project getProject(Long wsId, Long projectId) {
        return projectRepository.findByIdAndWorkspaceId(projectId, wsId)
                .filter(p -> !p.isArchived())
                .orElseThrow(() -> ApiException.notFound("项目不存在"));
    }

    private Label getLabel(Long wsId, Long labelId) {
        return labelRepository.findById(labelId)
                .filter(l -> wsId.equals(l.getWorkspaceId()))
                .orElseThrow(() -> ApiException.notFound("标签不存在"));
    }

    private TaskStatus parseStatusOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return TaskStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("未知任务状态：" + raw);
        }
    }

    private TaskStatus parseStatus(String raw, TaskStatus fallback) {
        TaskStatus status = parseStatusOrNull(raw);
        return status == null ? fallback : status;
    }

    private TaskPriority parsePriorityOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return TaskPriority.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("未知优先级：" + raw);
        }
    }

    private TaskPriority parsePriority(String raw, TaskPriority fallback) {
        TaskPriority priority = parsePriorityOrNull(raw);
        return priority == null ? fallback : priority;
    }

    private TaskType parseTypeOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return TaskType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("未知任务类型：" + raw);
        }
    }

    private TaskType parseType(String raw, TaskType fallback) {
        TaskType type = parseTypeOrNull(raw);
        return type == null ? fallback : type;
    }
}
