package com.astra.pm.milestone;

import com.astra.pm.common.ApiException;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskRepository;
import com.astra.pm.task.TaskStatus;
import com.astra.pm.workspace.MembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.astra.pm.milestone.MilestoneDtos.*;

/**
 * 里程碑与迭代。taskCount / doneCount 用项目任务列表在内存中聚合
 * （项目任务量小，避免给 TaskRepository 加派生查询）。
 */
@Service
@RequiredArgsConstructor
public class MilestoneService {

    private static final String MS_PLANNED = "PLANNED";
    private static final String MS_AT_RISK = "AT_RISK";
    private static final String MS_DONE = "DONE";
    private static final Set<String> MS_STATUSES = Set.of(MS_PLANNED, MS_AT_RISK, MS_DONE);

    private static final String SP_PLANNED = "PLANNED";
    private static final String SP_ACTIVE = "ACTIVE";
    private static final String SP_COMPLETED = "COMPLETED";
    private static final Set<String> SP_STATUSES = Set.of(SP_PLANNED, SP_ACTIVE, SP_COMPLETED);

    private final MilestoneRepository milestoneRepository;
    private final SprintRepository sprintRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final MembershipService membershipService;

    /* ---------------- 里程碑 ---------------- */

    @Transactional(readOnly = true)
    public List<MilestoneDto> milestones(Long workspaceId, Long projectId, Long userId) {
        membershipService.require(workspaceId, userId);
        requireProject(workspaceId, projectId);
        Map<Long, long[]> stats = milestoneStats(projectId);
        return milestoneRepository.findByProjectIdOrderByDueDateAsc(projectId).stream()
                .map(m -> toDto(m, stats))
                .toList();
    }

    @Transactional
    public MilestoneDto create(Long workspaceId, Long projectId, Long userId, CreateMilestoneReq req) {
        membershipService.requirePlanner(workspaceId, userId);
        requireProject(workspaceId, projectId);
        Milestone m = new Milestone();
        m.setProjectId(projectId);
        m.setName(req.name().trim());
        m.setDescription(req.description());
        m.setDueDate(req.dueDate());
        m.setStatus(normalizeMsStatus(req.status(), MS_PLANNED));
        m = milestoneRepository.save(m);
        return toDto(m, Map.of());
    }

    @Transactional
    public MilestoneDto update(Long workspaceId, Long milestoneId, Long userId, UpdateMilestoneReq req) {
        membershipService.requirePlanner(workspaceId, userId);
        Milestone m = getMilestone(milestoneId);
        requireProject(workspaceId, m.getProjectId());
        if (req.name() != null && !req.name().isBlank()) {
            m.setName(req.name().trim());
        }
        if (req.description() != null) {
            m.setDescription(req.description());
        }
        if (req.dueDate() != null) {
            m.setDueDate(req.dueDate());
        }
        if (req.status() != null && !req.status().isBlank()) {
            m.setStatus(normalizeMsStatus(req.status(), m.getStatus()));
        }
        m = milestoneRepository.save(m);
        return toDto(m, milestoneStats(m.getProjectId()));
    }

    @Transactional
    public void delete(Long workspaceId, Long milestoneId, Long userId) {
        membershipService.requirePlanner(workspaceId, userId);
        Milestone m = getMilestone(milestoneId);
        requireProject(workspaceId, m.getProjectId());
        // 解除任务与该里程碑的关联，避免脏引用
        List<Task> changed = new ArrayList<>();
        for (Task t : projectTasks(m.getProjectId())) {
            if (milestoneId.equals(t.getMilestoneId())) {
                t.setMilestoneId(null);
                changed.add(t);
            }
        }
        if (!changed.isEmpty()) {
            taskRepository.saveAll(changed);
        }
        milestoneRepository.delete(m);
    }

    private MilestoneDto toDto(Milestone m, Map<Long, long[]> stats) {
        long[] s = stats.getOrDefault(m.getId(), new long[]{0L, 0L});
        return new MilestoneDto(m.getId(), m.getName(), m.getDescription(), m.getDueDate(),
                m.getStatus(), s[0], s[1]);
    }

    private String normalizeMsStatus(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!MS_STATUSES.contains(value)) {
            throw ApiException.badRequest("未知里程碑状态：" + raw);
        }
        return value;
    }

    private Milestone getMilestone(Long id) {
        return milestoneRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("里程碑不存在"));
    }

    /** milestoneId -> [taskCount, doneCount] */
    private Map<Long, long[]> milestoneStats(Long projectId) {
        Map<Long, long[]> stats = new HashMap<>();
        for (Task t : projectTasks(projectId)) {
            Long milestoneId = t.getMilestoneId();
            if (milestoneId == null) {
                continue;
            }
            long[] s = stats.computeIfAbsent(milestoneId, k -> new long[]{0L, 0L});
            s[0]++;
            if (t.getStatus() == TaskStatus.DONE) {
                s[1]++;
            }
        }
        return stats;
    }

    /* ---------------- 迭代 ---------------- */

    @Transactional(readOnly = true)
    public List<SprintDto> sprints(Long workspaceId, Long projectId, Long userId) {
        membershipService.require(workspaceId, userId);
        requireProject(workspaceId, projectId);
        Map<Long, long[]> stats = sprintStats(projectId);
        return sprintRepository.findByProjectIdOrderByStartDateDesc(projectId).stream()
                .sorted(Comparator.comparingInt((Sprint s) -> SP_ACTIVE.equalsIgnoreCase(s.getStatus()) ? 0 : 1)
                        .thenComparing(Sprint::getStartDate, Comparator.nullsLast(Comparator.<java.time.LocalDate>reverseOrder())))
                .map(s -> toDto(s, stats))
                .toList();
    }

    @Transactional
    public SprintDto create(Long workspaceId, Long projectId, Long userId, CreateSprintReq req) {
        membershipService.requirePlanner(workspaceId, userId);
        requireProject(workspaceId, projectId);
        validateSprintDates(req.startDate(), req.endDate());
        Sprint s = new Sprint();
        s.setProjectId(projectId);
        s.setName(req.name().trim());
        s.setGoal(req.goal());
        s.setStartDate(req.startDate());
        s.setEndDate(req.endDate());
        s.setStatus(SP_PLANNED);
        s = sprintRepository.save(s);
        return toDto(s, Map.of());
    }

    @Transactional
    public SprintDto update(Long workspaceId, Long sprintId, Long userId, UpdateSprintReq req) {
        membershipService.requirePlanner(workspaceId, userId);
        Sprint s = getSprint(sprintId);
        requireProject(workspaceId, s.getProjectId());
        if (req.name() != null && !req.name().isBlank()) {
            s.setName(req.name().trim());
        }
        if (req.goal() != null) {
            s.setGoal(req.goal());
        }
        if (req.startDate() != null) {
            s.setStartDate(req.startDate());
        }
        if (req.endDate() != null) {
            s.setEndDate(req.endDate());
        }
        validateSprintDates(s.getStartDate(), s.getEndDate());
        if (req.status() != null && !req.status().isBlank()) {
            String status = normalizeSpStatus(req.status());
            if (SP_ACTIVE.equals(status)) {
                completeOtherActiveSprints(s.getProjectId(), s.getId());
            }
            s.setStatus(status);
        }
        s = sprintRepository.save(s);
        Map<Long, long[]> stats = sprintStats(s.getProjectId());
        return toDto(s, stats);
    }

    /** 启动迭代：同项目其它 ACTIVE 置 COMPLETED。 */
    @Transactional
    public SprintDto start(Long workspaceId, Long sprintId, Long userId) {
        membershipService.requirePlanner(workspaceId, userId);
        Sprint s = getSprint(sprintId);
        requireProject(workspaceId, s.getProjectId());
        completeOtherActiveSprints(s.getProjectId(), s.getId());
        s.setStatus(SP_ACTIVE);
        if (s.getStartDate() == null) {
            s.setStartDate(java.time.LocalDate.now());
        }
        s = sprintRepository.save(s);
        return toDto(s, sprintStats(s.getProjectId()));
    }

    /** 结束迭代。 */
    @Transactional
    public SprintDto complete(Long workspaceId, Long sprintId, Long userId) {
        membershipService.requirePlanner(workspaceId, userId);
        Sprint s = getSprint(sprintId);
        requireProject(workspaceId, s.getProjectId());
        s.setStatus(SP_COMPLETED);
        if (s.getEndDate() == null) {
            s.setEndDate(java.time.LocalDate.now());
        }
        s = sprintRepository.save(s);
        return toDto(s, sprintStats(s.getProjectId()));
    }

    private void completeOtherActiveSprints(Long projectId, Long keepSprintId) {
        List<Sprint> changed = new ArrayList<>();
        for (Sprint other : sprintRepository.findByProjectIdOrderByStartDateDesc(projectId)) {
            if (!other.getId().equals(keepSprintId) && SP_ACTIVE.equalsIgnoreCase(other.getStatus())) {
                other.setStatus(SP_COMPLETED);
                changed.add(other);
            }
        }
        if (!changed.isEmpty()) {
            sprintRepository.saveAll(changed);
        }
    }

    private SprintDto toDto(Sprint s, Map<Long, long[]> stats) {
        long[] c = stats.getOrDefault(s.getId(), new long[]{0L, 0L});
        return new SprintDto(s.getId(), s.getName(), s.getGoal(), s.getStartDate(), s.getEndDate(),
                s.getStatus(), c[0], c[1]);
    }

    private String normalizeSpStatus(String raw) {
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!SP_STATUSES.contains(value)) {
            throw ApiException.badRequest("未知迭代状态：" + raw);
        }
        return value;
    }

    private void validateSprintDates(java.time.LocalDate start, java.time.LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw ApiException.badRequest("迭代结束日期不能早于开始日期");
        }
    }

    private Sprint getSprint(Long id) {
        return sprintRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("迭代不存在"));
    }

    /** sprintId -> [taskCount, doneCount] */
    private Map<Long, long[]> sprintStats(Long projectId) {
        Map<Long, long[]> stats = new HashMap<>();
        for (Task t : projectTasks(projectId)) {
            Long sprintId = t.getSprintId();
            if (sprintId == null) {
                continue;
            }
            long[] c = stats.computeIfAbsent(sprintId, k -> new long[]{0L, 0L});
            c[0]++;
            if (t.getStatus() == TaskStatus.DONE) {
                c[1]++;
            }
        }
        return stats;
    }

    /* ---------------- 公共 ---------------- */

    private List<Task> projectTasks(Long projectId) {
        return taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId);
    }

    private Project requireProject(Long workspaceId, Long projectId) {
        Project project = projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("项目不存在"));
        if (project.isArchived()) {
            throw ApiException.notFound("项目不存在");
        }
        return project;
    }
}
