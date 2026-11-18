package com.astra.pm.worklog;

import com.astra.pm.activity.ActivityService;
import com.astra.pm.common.ApiException;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.task.TaskStatus;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.Membership;
import com.astra.pm.workspace.MembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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

import static com.astra.pm.worklog.WorklogDtos.*;

@Service
@RequiredArgsConstructor
public class WorklogService {

    private static final int DEFAULT_RANGE_DAYS = 30;
    private static final BigDecimal MAX_HOURS = new BigDecimal("24");

    private final WorklogRepository worklogRepository;
    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final MembershipService membershipService;
    private final ActivityService activityService;

    /* ---------------- 列表 ---------------- */

    @Transactional(readOnly = true)
    public List<WorklogDto> list(Long workspaceId, Long projectId, Long userId,
                                 LocalDate from, LocalDate to, Long filterUserId) {
        membershipService.require(workspaceId, userId);
        requireProject(workspaceId, projectId);
        LocalDate start = from != null ? from : LocalDate.now().minusDays(DEFAULT_RANGE_DAYS);
        LocalDate end = to != null ? to : LocalDate.now();
        if (start.isAfter(end)) {
            throw ApiException.badRequest("开始日期不能晚于结束日期");
        }
        List<Worklog> logs = worklogRepository.findByProjectIdAndWorkDateBetween(projectId, start, end);
        if (filterUserId != null) {
            logs = logs.stream().filter(w -> filterUserId.equals(w.getUserId())).toList();
        }
        Map<Long, Task> tasks = loadTasks(logs.stream().map(Worklog::getTaskId).toList());
        Map<Long, AppUser> users = loadUsers(logs.stream().map(Worklog::getUserId).toList());
        return logs.stream()
                .sorted(Comparator.comparing(Worklog::getWorkDate).reversed()
                        .thenComparing(Worklog::getId, Comparator.reverseOrder()))
                .map(w -> toDto(w, tasks.get(w.getTaskId()), users.get(w.getUserId())))
                .toList();
    }

    /* ---------------- 登记 / 删除 ---------------- */

    @Transactional
    public WorklogDto create(Long workspaceId, Long userId, CreateWorklogReq req) {
        membershipService.requireEditable(workspaceId, userId);
        BigDecimal hours = req.hours();
        if (hours == null) {
            throw ApiException.badRequest("工时不能为空");
        }
        if (hours.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiException.badRequest("工时必须大于 0");
        }
        if (hours.compareTo(MAX_HOURS) > 0) {
            throw ApiException.badRequest("单条工时不能超过 24 小时");
        }
        Task task = taskRepository.findByIdAndWorkspaceId(req.taskId(), workspaceId)
                .orElseThrow(() -> ApiException.notFound("任务不存在或不属于当前工作区"));
        if (task.isArchived()) {
            throw ApiException.notFound("任务不存在或不属于当前工作区");
        }
        Worklog w = new Worklog();
        w.setWorkspaceId(workspaceId);
        w.setProjectId(task.getProjectId());
        w.setTaskId(task.getId());
        w.setUserId(userId);
        w.setHours(hours.setScale(2, RoundingMode.HALF_UP));
        w.setWorkDate(req.workDate() != null ? req.workDate() : LocalDate.now());
        w.setNote(req.note());
        w = worklogRepository.save(w);

        task.setLastActivityAt(Instant.now());

        activityService.record(workspaceId, task.getProjectId(), task.getId(), userId, "WORKLOG_ADDED",
                "为 " + task.getTaskKey() + " 登记了 " + w.getHours().toPlainString() + " 小时工时",
                Map.of("hours", w.getHours().doubleValue(), "workDate", w.getWorkDate().toString()));

        AppUser user = userRepository.findById(userId).orElse(null);
        return toDto(w, task, user);
    }

    @Transactional
    public void delete(Long workspaceId, Long worklogId, Long userId) {
        Membership membership = membershipService.requireEditable(workspaceId, userId);
        Worklog w = worklogRepository.findById(worklogId)
                .orElseThrow(() -> ApiException.notFound("工时记录不存在"));
        if (!Objects.equals(w.getWorkspaceId(), workspaceId)) {
            throw ApiException.notFound("工时记录不存在");
        }
        if (!Objects.equals(w.getUserId(), userId) && !membership.getRole().canPlan()) {
            throw ApiException.forbidden("只能删除自己登记的工时");
        }
        worklogRepository.delete(w);
    }

    /* ---------------- 人天负载 ---------------- */

    @Transactional(readOnly = true)
    public List<WorkloadDto> workload(Long workspaceId, Long projectId, Long userId,
                                      LocalDate from, LocalDate to) {
        membershipService.require(workspaceId, userId);
        requireProject(workspaceId, projectId);
        LocalDate start = from != null ? from : LocalDate.now().minusDays(DEFAULT_RANGE_DAYS);
        LocalDate end = to != null ? to : LocalDate.now();
        if (start.isAfter(end)) {
            throw ApiException.badRequest("开始日期不能晚于结束日期");
        }

        Map<Long, BigDecimal> hoursByUser = new LinkedHashMap<>();
        for (Object[] row : worklogRepository.sumHoursByUser(projectId, start, end)) {
            Long uid = toLong(row[0]);
            if (uid != null) {
                hoursByUser.merge(uid, toBigDecimal(row[1]), BigDecimal::add);
            }
        }

        Map<Long, BigDecimal> estimateByUser = new LinkedHashMap<>();
        for (Task t : taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId)) {
            if (t.getAssigneeId() == null || t.getStatus() == TaskStatus.CANCELLED) {
                continue;
            }
            BigDecimal est = t.getEstimateHours() == null ? BigDecimal.ZERO : t.getEstimateHours();
            estimateByUser.merge(t.getAssigneeId(), est, BigDecimal::add);
        }

        Set<Long> userIds = new LinkedHashSet<>(hoursByUser.keySet());
        userIds.addAll(estimateByUser.keySet());
        Map<Long, AppUser> users = loadUsers(userIds);

        return userIds.stream()
                .map(id -> {
                    AppUser u = users.get(id);
                    return new WorkloadDto(id,
                            u == null ? null : u.getDisplayName(),
                            u == null ? null : u.getAvatarColor(),
                            round(hoursByUser.getOrDefault(id, BigDecimal.ZERO)),
                            round(estimateByUser.getOrDefault(id, BigDecimal.ZERO)));
                })
                .sorted(Comparator.comparingDouble(WorkloadDto::hours).reversed()
                        .thenComparing(WorkloadDto::userName, Comparator.nullsLast(String::compareTo)))
                .toList();
    }

    /* ---------------- 燃尽图 ---------------- */

    @Transactional(readOnly = true)
    public BurndownDto burndown(Long workspaceId, Long projectId, Long userId,
                                LocalDate from, LocalDate to) {
        membershipService.require(workspaceId, userId);
        requireProject(workspaceId, projectId);
        LocalDate start = from != null ? from : LocalDate.now().minusDays(DEFAULT_RANGE_DAYS);
        LocalDate end = to != null ? to : LocalDate.now();
        if (start.isAfter(end)) {
            throw ApiException.badRequest("开始日期不能晚于结束日期");
        }
        long span = ChronoUnit.DAYS.between(start, end);
        if (span > 366) {
            throw ApiException.badRequest("燃尽区间不能超过一年");
        }

        double totalEstimate = 0;
        List<Map.Entry<LocalDate, Double>> doneByDay = new ArrayList<>();
        for (Task t : taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId)) {
            if (t.getStatus() == TaskStatus.CANCELLED) {
                continue;
            }
            double est = t.getEstimateHours() == null ? 0d : t.getEstimateHours().doubleValue();
            totalEstimate += est;
            if (t.getStatus() == TaskStatus.DONE && t.getCompletedAt() != null) {
                doneByDay.add(Map.entry(toDate(t.getCompletedAt()), est));
            }
        }

        double totalSpent = 0;
        for (Object[] row : worklogRepository.sumHoursByDate(projectId, start, end)) {
            totalSpent += toBigDecimal(row[1]).doubleValue();
        }

        List<BurndownPoint> points = new ArrayList<>();
        long divisor = Math.max(1L, span);
        for (long i = 0; i <= span; i++) {
            LocalDate day = start.plusDays(i);
            double doneSoFar = 0;
            for (Map.Entry<LocalDate, Double> e : doneByDay) {
                if (!e.getKey().isAfter(day)) {
                    doneSoFar += e.getValue();
                }
            }
            double remaining = Math.max(0d, totalEstimate - doneSoFar);
            double ideal = Math.max(0d, totalEstimate * (1d - (double) i / divisor));
            points.add(new BurndownPoint(day, round(remaining), round(ideal)));
        }
        return new BurndownDto(round(totalEstimate), round(totalSpent), points);
    }

    /* ---------------- 内部工具 ---------------- */

    private WorklogDto toDto(Worklog w, Task task, AppUser user) {
        return new WorklogDto(w.getId(), w.getTaskId(),
                task == null ? null : task.getTaskKey(),
                task == null ? null : task.getTitle(),
                w.getUserId(),
                user == null ? null : user.getDisplayName(),
                user == null ? null : user.getAvatarColor(),
                round(w.getHours()), w.getWorkDate(), w.getNote());
    }

    private Project requireProject(Long workspaceId, Long projectId) {
        Project project = projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("项目不存在"));
        if (project.isArchived()) {
            throw ApiException.notFound("项目不存在");
        }
        return project;
    }

    private Map<Long, Task> loadTasks(Collection<Long> taskIds) {
        Set<Long> ids = taskIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return taskRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Task::getId, Function.identity()));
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

    private LocalDate toDate(Instant instant) {
        return instant.atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static double round(BigDecimal value) {
        return round(value == null ? 0d : value.doubleValue());
    }

    private static double round(double value) {
        return Math.round(value * 100d) / 100d;
    }
}
