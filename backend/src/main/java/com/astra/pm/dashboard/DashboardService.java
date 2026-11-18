package com.astra.pm.dashboard;

import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.project.ProjectStatus;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskPriority;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.task.TaskStatus;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.worklog.WorklogRepository;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.MembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 工作区仪表盘总览。所有聚合都在内存中基于「项目 -> 未归档任务」完成，
 * 不新增 Repository 方法。
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int WORKLOAD_DAYS = 30;
    private static final int UPCOMING_DAYS = 14;
    private static final int UPCOMING_LIMIT = 10;

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final MembershipRepository membershipRepository;
    private final WorklogRepository worklogRepository;
    private final UserRepository userRepository;
    private final MembershipService membershipService;

    @Transactional(readOnly = true)
    public Overview overview(Long workspaceId, Long userId) {
        membershipService.require(workspaceId, userId);

        LocalDate today = LocalDate.now();
        LocalDate dueSoonUntil = today.plusDays(7);
        LocalDate upcomingUntil = today.plusDays(UPCOMING_DAYS);

        List<Project> projects = projectRepository.findByWorkspaceIdAndArchivedFalseOrderByCreatedAtDesc(workspaceId);

        long taskCount = 0;
        long openTaskCount = 0;
        long doneTaskCount = 0;
        long overdueCount = 0;
        long dueSoonCount = 0;
        long myOpenTaskCount = 0;
        long activeProjectCount = 0;

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (TaskStatus status : TaskStatus.values()) {
            statusCounts.put(status.name(), 0L);
        }
        Map<String, Long> priorityCounts = new LinkedHashMap<>();
        for (TaskPriority priority : TaskPriority.values()) {
            priorityCounts.put(priority.name(), 0L);
        }

        List<ProjectSummary> projectSummaries = new ArrayList<>();
        List<Task> allTasks = new ArrayList<>();

        for (Project project : projects) {
            if (ProjectStatus.ACTIVE.equals(project.getStatus())) {
                activeProjectCount++;
            }
            List<Task> tasks = taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(project.getId());
            allTasks.addAll(tasks);

            long projectTotal = tasks.size();
            long projectDone = 0;
            long projectOverdue = 0;
            for (Task task : tasks) {
                taskCount++;
                if (task.getStatus() == TaskStatus.DONE) {
                    doneTaskCount++;
                    projectDone++;
                } else if (task.getStatus() != TaskStatus.CANCELLED) {
                    openTaskCount++;
                }
                if (isOverdue(task, today)) {
                    overdueCount++;
                    projectOverdue++;
                }
                if (isDueSoon(task, today, dueSoonUntil)) {
                    dueSoonCount++;
                }
                if (userId.equals(task.getAssigneeId()) && isOpen(task)) {
                    myOpenTaskCount++;
                }
                statusCounts.merge(task.getStatus().name(), 1L, Long::sum);
                priorityCounts.merge(task.getPriority().name(), 1L, Long::sum);
            }

            int progress = projectTotal == 0 ? 0 : (int) Math.round(projectDone * 100d / projectTotal);
            projectSummaries.add(new ProjectSummary(project.getId(), project.getName(), project.getProjectKey(),
                    project.getColor(), progress, projectTotal, projectDone, projectOverdue));
        }

        Map<Long, String> projectNames = projects.stream()
                .collect(Collectors.toMap(Project::getId, Project::getName, (a, b) -> a));

        long memberCount = membershipRepository.countByWorkspaceId(workspaceId);

        LocalDate workloadFrom = today.minusDays(WORKLOAD_DAYS - 1L);
        List<WorkloadItem> workload = workload(projects, workloadFrom, today);

        List<UpcomingTask> upcoming = allTasks.stream()
                .filter(t -> t.getDueDate() != null)
                .filter(t -> !t.getDueDate().isBefore(today) && !t.getDueDate().isAfter(upcomingUntil))
                .filter(t -> t.getStatus() != TaskStatus.DONE && t.getStatus() != TaskStatus.CANCELLED)
                .sorted(Comparator.comparing(Task::getDueDate).thenComparing(Task::getId))
                .limit(UPCOMING_LIMIT)
                .map(t -> new UpcomingTask(t.getId(), t.getTaskKey(), t.getTitle(), t.getProjectId(),
                        projectNames.get(t.getProjectId()), t.getDueDate(), t.getStatus().name()))
                .toList();

        List<StatusCount> statusDistribution = statusCounts.entrySet().stream()
                .map(e -> new StatusCount(e.getKey(), e.getValue()))
                .toList();
        List<PriorityCount> priorityDistribution = priorityCounts.entrySet().stream()
                .map(e -> new PriorityCount(e.getKey(), e.getValue()))
                .toList();

        return new Overview(projects.size(), activeProjectCount, taskCount, openTaskCount, doneTaskCount,
                overdueCount, dueSoonCount, myOpenTaskCount, memberCount,
                statusDistribution, priorityDistribution, workload, projectSummaries, upcoming);
    }

    /** 近 30 天按人汇总工时（跨该工作区所有项目）。 */
    private List<WorkloadItem> workload(List<Project> projects, LocalDate from, LocalDate to) {
        Map<Long, BigDecimal> hoursByUser = new LinkedHashMap<>();
        for (Project project : projects) {
            for (Object[] row : worklogRepository.sumHoursByUser(project.getId(), from, to)) {
                Long uid = toLong(row[0]);
                if (uid != null) {
                    hoursByUser.merge(uid, toBigDecimal(row[1]), BigDecimal::add);
                }
            }
        }
        List<Long> userIdList = hoursByUser.entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue().compareTo(BigDecimal.ZERO) > 0)
                .sorted(Map.Entry.<Long, BigDecimal>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .toList();
        Map<Long, AppUser> users = loadUsers(userIdList);
        return userIdList.stream()
                .map(id -> {
                    AppUser user = users.get(id);
                    return new WorkloadItem(id,
                            user == null ? null : user.getDisplayName(),
                            user == null ? null : user.getAvatarColor(),
                            round(hoursByUser.getOrDefault(id, BigDecimal.ZERO)));
                })
                .toList();
    }

    private boolean isOpen(Task task) {
        return task.getStatus() != TaskStatus.DONE && task.getStatus() != TaskStatus.CANCELLED;
    }

    private boolean isOverdue(Task task, LocalDate today) {
        return isOpen(task) && task.getDueDate() != null && task.getDueDate().isBefore(today);
    }

    private boolean isDueSoon(Task task, LocalDate today, LocalDate until) {
        return task.getDueDate() != null
                && !task.getDueDate().isBefore(today)
                && !task.getDueDate().isAfter(until);
    }

    private Map<Long, AppUser> loadUsers(Collection<Long> userIds) {
        Set<Long> ids = userIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.longValue();
        }
        return Long.valueOf(value.toString());
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal b) {
            return b;
        }
        if (value instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        return new BigDecimal(value.toString());
    }

    private static double round(BigDecimal value) {
        double v = value == null ? 0d : value.doubleValue();
        return Math.round(v * 100d) / 100d;
    }

    /* ---------------- DTO ---------------- */

    public record Overview(long projectCount, long activeProjectCount, long taskCount, long openTaskCount,
                           long doneTaskCount, long overdueCount, long dueSoonCount, long myOpenTaskCount,
                           long memberCount,
                           List<StatusCount> statusDistribution,
                           List<PriorityCount> priorityDistribution,
                           List<WorkloadItem> workload,
                           List<ProjectSummary> projects,
                           List<UpcomingTask> upcoming) {
    }

    public record StatusCount(String status, long count) {
    }

    public record PriorityCount(String priority, long count) {
    }

    public record WorkloadItem(Long userId, String userName, String userColor, double hours) {
    }

    public record ProjectSummary(Long id, String name, String projectKey, String color,
                                 int progress, long taskCount, long doneCount, long overdueCount) {
    }

    public record UpcomingTask(Long id, String taskKey, String title, Long projectId, String projectName,
                               LocalDate dueDate, String status) {
    }
}
