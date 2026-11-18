package com.astra.pm.ai;

import com.astra.pm.activity.ActivityService;
import com.astra.pm.common.ApiException;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.task.Comment;
import com.astra.pm.task.CommentRepository;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskPriority;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.task.TaskStatus;
import com.astra.pm.task.TaskType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * AI 工具的写操作落在这里：需要事务（projectRepository.bumpTaskSeq 是 @Modifying 查询），
 * 所以不能直接写在 ToolRegistry 的 lambda 里——那样 @Transactional 不会生效。
 */
@Service
@RequiredArgsConstructor
public class AiToolActions {

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final CommentRepository commentRepository;
    private final ActivityService activityService;

    public record NewTask(String title, String description, TaskStatus status, TaskPriority priority,
                          TaskType type, Long assigneeId, Long parentId, LocalDate startDate,
                          LocalDate dueDate, BigDecimal estimateHours) {
    }

    public record TaskPatch(String title, String description, TaskStatus status, TaskPriority priority,
                            TaskType type, Long assigneeId, Long parentId, LocalDate startDate,
                            LocalDate dueDate, BigDecimal estimateHours) {
    }

    @Transactional
    public Task create(Long workspaceId, Long userId, Long projectId, NewTask input) {
        Project project = projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("项目不存在或不在当前工作区"));
        String projectKey = project.getProjectKey();
        TaskStatus status = input.status() == null ? TaskStatus.TODO : input.status();
        int rank = nextRank(projectId, status);

        // 任务编号走 Project.taskSeq 原子自增，和任务模块保持同一套规则
        projectRepository.bumpTaskSeq(projectId);
        Long seq = projectRepository.currentTaskSeq(projectId);
        if (seq == null) {
            seq = 1L;
        }

        Task task = new Task();
        task.setWorkspaceId(workspaceId);
        task.setProjectId(projectId);
        task.setParentId(input.parentId());
        task.setTaskKey(projectKey + "-" + seq);
        task.setTitle(trimTitle(input.title()));
        task.setDescription(input.description());
        task.setStatus(status);
        task.setPriority(input.priority() == null ? TaskPriority.MEDIUM : input.priority());
        task.setType(input.type() == null ? TaskType.TASK : input.type());
        task.setAssigneeId(input.assigneeId());
        task.setReporterId(userId);
        task.setStartDate(input.startDate());
        task.setDueDate(input.dueDate());
        task.setEstimateHours(input.estimateHours());
        task.setBoardRank(rank);
        task.setLastActivityAt(Instant.now());
        if (status == TaskStatus.DONE) {
            task.setCompletedAt(Instant.now());
        }
        taskRepository.save(task);

        activityService.record(workspaceId, projectId, task.getId(), userId, "TASK_CREATED",
                "AI 创建任务 " + task.getTaskKey() + " " + task.getTitle(), null);
        return task;
    }

    @Transactional
    public Task update(Long workspaceId, Long userId, Long taskId, TaskPatch patch) {
        Task task = taskRepository.findByIdAndWorkspaceId(taskId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
        if (patch.title() != null) {
            task.setTitle(trimTitle(patch.title()));
        }
        if (patch.description() != null) {
            task.setDescription(patch.description());
        }
        if (patch.priority() != null) {
            task.setPriority(patch.priority());
        }
        if (patch.type() != null) {
            task.setType(patch.type());
        }
        if (patch.assigneeId() != null) {
            task.setAssigneeId(patch.assigneeId());
        }
        if (patch.parentId() != null) {
            if (patch.parentId().equals(taskId)) {
                throw ApiException.badRequest("任务不能把自己设为父任务");
            }
            task.setParentId(patch.parentId());
        }
        if (patch.startDate() != null) {
            task.setStartDate(patch.startDate());
        }
        if (patch.dueDate() != null) {
            task.setDueDate(patch.dueDate());
        }
        if (patch.estimateHours() != null) {
            task.setEstimateHours(patch.estimateHours());
        }
        if (patch.status() != null && patch.status() != task.getStatus()) {
            TaskStatus old = task.getStatus();
            task.setStatus(patch.status());
            task.setBoardRank(nextRank(task.getProjectId(), patch.status()));
            // 状态机：进 DONE 写 completedAt，离开 DONE 清空
            if (patch.status() == TaskStatus.DONE) {
                task.setCompletedAt(Instant.now());
            } else if (old == TaskStatus.DONE) {
                task.setCompletedAt(null);
            }
        }
        task.setLastActivityAt(Instant.now());
        taskRepository.save(task);

        activityService.record(workspaceId, task.getProjectId(), task.getId(), userId, "TASK_UPDATED",
                "AI 更新任务 " + task.getTaskKey(), null);
        return task;
    }

    @Transactional
    public Task assign(Long workspaceId, Long userId, Long taskId, Long assigneeId) {
        Task task = taskRepository.findByIdAndWorkspaceId(taskId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
        task.setAssigneeId(assigneeId);
        task.setLastActivityAt(Instant.now());
        taskRepository.save(task);
        activityService.record(workspaceId, task.getProjectId(), task.getId(), userId,
                "TASK_ASSIGNED", "AI 调整任务 " + task.getTaskKey() + " 的负责人", null);
        return task;
    }

    @Transactional
    public Comment comment(Long workspaceId, Long userId, Long taskId, String content) {
        Task task = taskRepository.findByIdAndWorkspaceId(taskId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
        if (content == null || content.isBlank()) {
            throw ApiException.badRequest("评论内容不能为空");
        }
        Comment comment = new Comment();
        comment.setTaskId(taskId);
        comment.setAuthorId(userId);
        comment.setContent(content.trim());
        commentRepository.save(comment);

        task.setLastActivityAt(Instant.now());
        taskRepository.save(task);
        activityService.record(workspaceId, task.getProjectId(), taskId, userId, "COMMENT_ADDED",
                "AI 在 " + task.getTaskKey() + " 添加了评论", null);
        return comment;
    }

    /** 新建任务放目标列末尾 */
    private int nextRank(Long projectId, TaskStatus status) {
        List<Task> existing = taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId);
        int max = 0;
        for (Task t : existing) {
            if (t.getStatus() == status) {
                max = Math.max(max, t.getBoardRank() == null ? 0 : t.getBoardRank());
            }
        }
        return max + 1;
    }

    private String trimTitle(String title) {
        if (title == null || title.isBlank()) {
            throw ApiException.badRequest("任务标题不能为空");
        }
        String t = title.trim();
        return t.length() > 300 ? t.substring(0, 300) : t;
    }
}
