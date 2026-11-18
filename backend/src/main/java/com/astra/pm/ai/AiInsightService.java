package com.astra.pm.ai;

import com.astra.pm.common.ApiException;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.task.Task;
import com.astra.pm.task.TaskPriority;
import com.astra.pm.task.TaskStatus;
import com.astra.pm.task.TaskType;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.worklog.Worklog;
import com.astra.pm.worklog.WorklogRepository;
import com.astra.pm.workspace.Membership;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.MembershipService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 三个一次性生成能力：任务拆解、周报、风险扫描。
 * 都只读取当前工作区（或指定项目）的数据拼成文本摘要再交给模型，避免把整表数据塞进上下文。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiInsightService {

    private static final int TASK_SCAN_LIMIT = 500;
    private static final int MAX_BREAKDOWN_TASKS = 20;

    private final LlmClient llmClient;
    private final AiToolRegistry toolRegistry;
    private final AiToolActions toolActions;
    private final AiChatService chatService;
    private final MembershipService membershipService;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final WorklogRepository worklogRepository;
    private final MembershipRepository membershipRepository;
    private final ObjectMapper objectMapper;

    // ==== 任务拆解 ====

    public AiBreakdownDtos.BreakdownResponse breakdown(Long workspaceId, Long userId,
                                                       AiBreakdownDtos.BreakdownRequest request) {
        long start = System.nanoTime();
        String model = null;
        int promptTokens = 0;
        int completionTokens = 0;
        boolean success = false;
        String errorMessage = null;
        try {
            chatService.ensureEnabled();
            membershipService.require(workspaceId, userId);
            if (request == null || request.requirement() == null || request.requirement().isBlank()) {
                throw ApiException.badRequest("需求内容不能为空");
            }
            Project project = requireProject(workspaceId, request.projectId());
            int maxTasks = request.maxTasks() == null
                    ? 8 : Math.max(1, Math.min(request.maxTasks(), MAX_BREAKDOWN_TASKS));
            model = llmClient.model();

            List<LlmClient.ChatMessage> messages = List.of(
                    LlmClient.ChatMessage.system(PromptTemplates.systemPrompt(null, LocalDate.now(),
                            projectContext(project), false)),
                    LlmClient.ChatMessage.user(PromptTemplates.breakdownPrompt(request.requirement(), maxTasks)));
            LlmClient.ChatResult result = llmClient.chat(messages, List.of());
            promptTokens = result.usage().promptTokens();
            completionTokens = result.usage().completionTokens();
            success = true;
            return new AiBreakdownDtos.BreakdownResponse(parseBreakdown(result.content()));
        } catch (RuntimeException e) {
            errorMessage = messageOf(e);
            throw e;
        } finally {
            chatService.recordUsage(workspaceId, userId, "breakdown", model, promptTokens, completionTokens,
                    (System.nanoTime() - start) / 1_000_000L, success, errorMessage);
        }
    }

    /** 拆解结果批量落库：父任务 + 子任务，整体一个事务 */
    @Transactional
    public AiBreakdownDtos.ApplyResponse applyBreakdown(Long workspaceId, Long userId,
                                                         AiBreakdownDtos.ApplyRequest request) {
        chatService.ensureEnabled();
        membershipService.requireEditable(workspaceId, userId);
        if (request == null || request.projectId() == null) {
            throw ApiException.badRequest("缺少 projectId");
        }
        if (request.tasks() == null || request.tasks().isEmpty()) {
            throw ApiException.badRequest("任务列表为空");
        }
        requireProject(workspaceId, request.projectId());

        int created = 0;
        for (AiBreakdownDtos.TaskItem item : request.tasks()) {
            if (item == null || item.title() == null || item.title().isBlank()) {
                continue;
            }
            Task parent = toolActions.create(workspaceId, userId, request.projectId(),
                    new AiToolActions.NewTask(item.title(), item.description(), TaskStatus.TODO,
                            priorityEnum(item.priority()), TaskType.TASK, null, null, null, null,
                            item.estimateHours()));
            created++;
            if (item.subtasks() == null) {
                continue;
            }
            for (AiBreakdownDtos.Subtask subtask : item.subtasks()) {
                if (subtask == null || subtask.title() == null || subtask.title().isBlank()) {
                    continue;
                }
                BigDecimal hours = subtask.estimateHours() == null
                        ? null : BigDecimal.valueOf(subtask.estimateHours());
                toolActions.create(workspaceId, userId, request.projectId(),
                        new AiToolActions.NewTask(subtask.title(), null, TaskStatus.TODO,
                                priorityEnum(item.priority()), TaskType.TASK, null, parent.getId(),
                                null, null, hours));
                created++;
            }
        }
        return new AiBreakdownDtos.ApplyResponse(created);
    }

    // ==== 周报 ====

    public AiInsightDtos.WeeklyReportResponse weeklyReport(Long workspaceId, Long userId,
                                                            AiInsightDtos.WeeklyReportRequest request) {
        long start = System.nanoTime();
        String model = null;
        int promptTokens = 0;
        int completionTokens = 0;
        boolean success = false;
        String errorMessage = null;
        try {
            chatService.ensureEnabled();
            membershipService.require(workspaceId, userId);
            LocalDate to = request == null || request.to() == null ? LocalDate.now() : request.to();
            LocalDate from = request == null || request.from() == null ? to.minusDays(6) : request.from();
            if (to.isBefore(from)) {
                LocalDate swap = from;
                from = to;
                to = swap;
            }
            Project project = request == null || request.projectId() == null
                    ? null : requireProject(workspaceId, request.projectId());
            model = llmClient.model();

            String digest = weeklyDigest(workspaceId, project, from, to);
            List<LlmClient.ChatMessage> messages = List.of(
                    LlmClient.ChatMessage.system(PromptTemplates.systemPrompt(null, LocalDate.now(),
                            projectContext(project), false)),
                    LlmClient.ChatMessage.user(PromptTemplates.weeklyReportPrompt(digest, from, to)));
            LlmClient.ChatResult result = llmClient.chat(messages, List.of());
            promptTokens = result.usage().promptTokens();
            completionTokens = result.usage().completionTokens();
            success = true;
            String markdown = PromptTemplates.stripFences(result.content());
            return new AiInsightDtos.WeeklyReportResponse(
                    markdown == null || markdown.isBlank() ? "本周暂无可用数据。" : markdown);
        } catch (RuntimeException e) {
            errorMessage = messageOf(e);
            throw e;
        } finally {
            chatService.recordUsage(workspaceId, userId, "weekly-report", model, promptTokens, completionTokens,
                    (System.nanoTime() - start) / 1_000_000L, success, errorMessage);
        }
    }

    // ==== 风险扫描 ====

    public AiInsightDtos.RiskScanResponse riskScan(Long workspaceId, Long userId,
                                                   AiInsightDtos.RiskScanRequest request) {
        long start = System.nanoTime();
        String model = null;
        int promptTokens = 0;
        int completionTokens = 0;
        boolean success = false;
        String errorMessage = null;
        try {
            chatService.ensureEnabled();
            membershipService.require(workspaceId, userId);
            Project project = request == null || request.projectId() == null
                    ? null : requireProject(workspaceId, request.projectId());
            model = llmClient.model();

            String digest = riskDigest(workspaceId, project);
            List<LlmClient.ChatMessage> messages = List.of(
                    LlmClient.ChatMessage.system(PromptTemplates.systemPrompt(null, LocalDate.now(),
                            projectContext(project), false)),
                    LlmClient.ChatMessage.user(PromptTemplates.riskScanPrompt(digest, LocalDate.now())));
            LlmClient.ChatResult result = llmClient.chat(messages, List.of());
            promptTokens = result.usage().promptTokens();
            completionTokens = result.usage().completionTokens();
            success = true;
            return new AiInsightDtos.RiskScanResponse(parseRisks(result.content()));
        } catch (RuntimeException e) {
            errorMessage = messageOf(e);
            throw e;
        } finally {
            chatService.recordUsage(workspaceId, userId, "risk-scan", model, promptTokens, completionTokens,
                    (System.nanoTime() - start) / 1_000_000L, success, errorMessage);
        }
    }

    // ==== 数据摘要 ====

    private String weeklyDigest(Long workspaceId, Project project, LocalDate from, LocalDate to) {
        Long projectId = project == null ? null : project.getId();
        List<Task> tasks = toolRegistry.queryTasks(workspaceId, projectId, null, null, null, TASK_SCAN_LIMIT);
        Set<Long> involvedIds = assigneeIds(tasks);
        involvedIds.addAll(memberIds(workspaceId));
        Map<Long, String> names = userNameMap(involvedIds);
        ZoneId zone = ZoneId.systemDefault();
        Instant fromInstant = from.atStartOfDay(zone).toInstant();
        Instant toInstant = to.plusDays(1).atStartOfDay(zone).toInstant();
        LocalDate today = LocalDate.now();

        int created = 0;
        int completed = 0;
        int inProgress = 0;
        int overdue = 0;
        StringBuilder completedLines = new StringBuilder();
        StringBuilder overdueLines = new StringBuilder();
        StringBuilder progressLines = new StringBuilder();
        for (Task task : tasks) {
            if (inRange(task.getCreatedAt(), fromInstant, toInstant)) {
                created++;
            }
            if (inRange(task.getCompletedAt(), fromInstant, toInstant)) {
                completed++;
                appendLine(completedLines, "- " + task.getTaskKey() + " " + task.getTitle()
                        + "（负责人：" + nameOf(names, task.getAssigneeId()) + "）");
            }
            boolean open = task.getStatus() != TaskStatus.DONE && task.getStatus() != TaskStatus.CANCELLED;
            if (open && task.getStatus() == TaskStatus.IN_PROGRESS) {
                inProgress++;
                appendLine(progressLines, "- " + task.getTaskKey() + " " + task.getTitle()
                        + "（" + nameOf(names, task.getAssigneeId()) + "，截止 " + task.getDueDate() + "）");
            }
            if (open && task.getDueDate() != null && task.getDueDate().isBefore(today)) {
                overdue++;
                appendLine(overdueLines, "- " + task.getTaskKey() + " " + task.getTitle()
                        + "（" + nameOf(names, task.getAssigneeId()) + "，应于 " + task.getDueDate() + " 完成）");
            }
        }

        StringBuilder digest = new StringBuilder();
        digest.append("范围：").append(project == null ? "整个工作区" : project.getName() + "（" + project.getProjectKey() + "）").append('\n');
        digest.append("统计窗口：").append(from).append(" 至 ").append(to).append('\n');
        digest.append("新增任务 ").append(created).append(" 个，完成任务 ").append(completed)
                .append(" 个，进行中 ").append(inProgress).append(" 个，逾期 ").append(overdue).append(" 个。\n");
        digest.append("\n已完成任务：\n").append(orEmpty(completedLines));
        digest.append("\n进行中任务：\n").append(orEmpty(progressLines));
        digest.append("\n逾期任务：\n").append(orEmpty(overdueLines));
        digest.append("\n工时（").append(from).append(" 至 ").append(to).append("）：\n");
        Map<Long, BigDecimal> hours = new LinkedHashMap<>();
        if (projectId != null) {
            for (Object[] row : worklogRepository.sumHoursByUser(projectId, from, to)) {
                if (row != null && row.length >= 2 && row[0] instanceof Number number) {
                    hours.put(number.longValue(), toDecimal(row[1]));
                }
            }
        } else {
            for (Long userId : memberIds(workspaceId)) {
                BigDecimal sum = BigDecimal.ZERO;
                for (Worklog worklog : worklogRepository.findByUserIdAndWorkDateBetween(userId, from, to)) {
                    if (worklog.getHours() != null) {
                        sum = sum.add(worklog.getHours());
                    }
                }
                hours.put(userId, sum);
            }
        }
        if (hours.isEmpty()) {
            digest.append("- 无工时记录\n");
        } else {
            for (Map.Entry<Long, BigDecimal> entry : hours.entrySet()) {
                digest.append("- ").append(nameOf(names, entry.getKey())).append(" ")
                        .append(entry.getValue().stripTrailingZeros().toPlainString()).append(" 小时\n");
            }
        }
        return digest.toString();
    }

    private String riskDigest(Long workspaceId, Project project) {
        Long projectId = project == null ? null : project.getId();
        List<Task> tasks = toolRegistry.queryTasks(workspaceId, projectId, null, null, null, TASK_SCAN_LIMIT);
        Map<Long, String> names = userNameMap(assigneeIds(tasks));
        LocalDate today = LocalDate.now();
        Instant staleBefore = Instant.now().minusSeconds(7L * 24 * 3600);

        StringBuilder digest = new StringBuilder();
        digest.append("范围：").append(project == null ? "整个工作区" : project.getName() + "（" + project.getProjectKey() + "）")
                .append("，扫描时间：").append(today).append('\n');

        StringBuilder overdueLines = new StringBuilder();
        StringBuilder soonLines = new StringBuilder();
        StringBuilder staleLines = new StringBuilder();
        StringBuilder unassignedLines = new StringBuilder();
        Map<Long, Integer> openByUser = new HashMap<>();
        int openTotal = 0;
        for (Task task : tasks) {
            boolean open = task.getStatus() != TaskStatus.DONE && task.getStatus() != TaskStatus.CANCELLED;
            if (!open) {
                continue;
            }
            openTotal++;
            if (task.getAssigneeId() != null) {
                openByUser.merge(task.getAssigneeId(), 1, Integer::sum);
            }
            if (task.getDueDate() != null && task.getDueDate().isBefore(today)) {
                long days = today.toEpochDay() - task.getDueDate().toEpochDay();
                appendLine(overdueLines, "- taskId=" + task.getId() + " " + task.getTaskKey() + " " + task.getTitle()
                        + "（负责人：" + nameOf(names, task.getAssigneeId()) + "，逾期 " + days + " 天，状态 "
                        + task.getStatus() + "）");
            } else if (task.getDueDate() != null && !task.getDueDate().isAfter(today.plusDays(3))) {
                appendLine(soonLines, "- taskId=" + task.getId() + " " + task.getTaskKey() + " " + task.getTitle()
                        + "（" + nameOf(names, task.getAssigneeId()) + "，截止 " + task.getDueDate() + "）");
            }
            Instant lastActivity = task.getLastActivityAt() != null ? task.getLastActivityAt() : task.getCreatedAt();
            if (lastActivity != null && lastActivity.isBefore(staleBefore)) {
                appendLine(staleLines, "- taskId=" + task.getId() + " " + task.getTaskKey() + " " + task.getTitle()
                        + "（最后更新 " + lastActivity.atZone(ZoneId.systemDefault()).toLocalDate()
                        + "，状态 " + task.getStatus() + "）");
            }
            if (task.getAssigneeId() == null) {
                appendLine(unassignedLines, "- taskId=" + task.getId() + " " + task.getTaskKey() + " " + task.getTitle());
            }
        }

        digest.append("未完成任务共 ").append(openTotal).append(" 个。\n");
        digest.append("\n逾期任务：\n").append(orEmpty(overdueLines));
        digest.append("\n3 天内到期：\n").append(orEmpty(soonLines));
        digest.append("\n7 天以上无更新：\n").append(orEmpty(staleLines));
        digest.append("\n无人负责：\n").append(orEmpty(unassignedLines));
        digest.append("\n成员在手任务数：\n");
        if (openByUser.isEmpty()) {
            digest.append("- 无\n");
        } else {
            for (Map.Entry<Long, Integer> entry : openByUser.entrySet()) {
                digest.append("- ").append(nameOf(names, entry.getKey())).append("：")
                        .append(entry.getValue()).append(" 个\n");
            }
        }
        return digest.toString();
    }

    // ==== 解析 ====

    private List<AiBreakdownDtos.TaskItem> parseBreakdown(String raw) {
        JsonNode root = PromptTemplates.readJson(objectMapper, raw);
        if (root == null) {
            throw ApiException.upstream("模型返回的任务拆解不是合法 JSON，请重试");
        }
        JsonNode array = root.isArray() ? root : root.path("tasks");
        List<AiBreakdownDtos.TaskItem> tasks = new ArrayList<>();
        if (array.isArray()) {
            for (JsonNode node : array) {
                String title = textOf(node, "title");
                if (title == null) {
                    continue;
                }
                List<AiBreakdownDtos.Subtask> subtasks = new ArrayList<>();
                JsonNode subtaskNodes = node.path("subtasks");
                if (subtaskNodes.isArray()) {
                    for (JsonNode subtaskNode : subtaskNodes) {
                        String subtaskTitle = textOf(subtaskNode, "title");
                        if (subtaskTitle != null) {
                            subtasks.add(new AiBreakdownDtos.Subtask(subtaskTitle,
                                    intOrNull(subtaskNode, "estimateHours")));
                        }
                    }
                }
                tasks.add(new AiBreakdownDtos.TaskItem(title, textOf(node, "description"),
                        priorityOf(textOf(node, "priority")), decimalOrNull(node, "estimateHours"), subtasks));
                if (tasks.size() >= MAX_BREAKDOWN_TASKS) {
                    break;
                }
            }
        }
        if (tasks.isEmpty()) {
            throw ApiException.upstream("模型没有给出可用的任务拆解，请把需求描述得更具体后重试");
        }
        return tasks;
    }

    private List<AiInsightDtos.RiskItem> parseRisks(String raw) {
        JsonNode root = PromptTemplates.readJson(objectMapper, raw);
        if (root == null) {
            throw ApiException.upstream("模型返回的风险扫描结果不是合法 JSON，请重试");
        }
        JsonNode array = root.isArray() ? root : root.path("risks");
        List<AiInsightDtos.RiskItem> risks = new ArrayList<>();
        if (array.isArray()) {
            for (JsonNode node : array) {
                String title = textOf(node, "title");
                if (title == null) {
                    continue;
                }
                JsonNode taskIdNode = node.get("taskId");
                Long taskId = taskIdNode == null || taskIdNode.isNull() ? null
                        : (taskIdNode.isNumber() ? taskIdNode.asLong() : null);
                risks.add(new AiInsightDtos.RiskItem(levelOf(textOf(node, "level")), title,
                        textOf(node, "detail"), taskId, textOf(node, "suggestion")));
                if (risks.size() >= 8) {
                    break;
                }
            }
        }
        return risks;
    }

    private String textOf(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        String text = value.isTextual() ? value.asText() : value.toString();
        return text == null || text.isBlank() ? null : text.trim();
    }

    private Integer intOrNull(JsonNode node, String field) {
        BigDecimal value = decimalOrNull(node, field);
        return value == null ? null : value.intValue();
    }

    private BigDecimal decimalOrNull(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        if (value.isNumber()) {
            return value.decimalValue();
        }
        if (value.isTextual()) {
            try {
                return new BigDecimal(value.asText().trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private String priorityOf(String raw) {
        return priorityEnum(raw).name();
    }

    private TaskPriority priorityEnum(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase();
        for (TaskPriority priority : TaskPriority.values()) {
            if (priority.name().equals(value)) {
                return priority;
            }
        }
        return TaskPriority.MEDIUM;
    }

    private String levelOf(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase();
        return switch (value) {
            case "HIGH", "MEDIUM", "LOW" -> value;
            default -> "MEDIUM";
        };
    }

    // ==== 小工具 ====

    private Project requireProject(Long workspaceId, Long projectId) {
        if (projectId == null) {
            throw ApiException.badRequest("缺少 projectId");
        }
        return projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("项目不存在或不在当前工作区"));
    }

    private String projectContext(Project project) {
        if (project == null) {
            return null;
        }
        return "当前项目：" + project.getName() + "（" + project.getProjectKey()
                + "，projectId=" + project.getId() + "）。";
    }

    private List<Long> memberIds(Long workspaceId) {
        List<Long> ids = new ArrayList<>();
        for (Membership membership : membershipRepository.findByWorkspaceId(workspaceId)) {
            ids.add(membership.getUserId());
        }
        return ids;
    }

    private Set<Long> assigneeIds(List<Task> tasks) {
        Set<Long> ids = new LinkedHashSet<>();
        for (Task task : tasks) {
            if (task.getAssigneeId() != null) {
                ids.add(task.getAssigneeId());
            }
        }
        return ids;
    }

    private Map<Long, String> userNameMap(Collection<Long> userIds) {
        Map<Long, String> names = new HashMap<>();
        if (userIds == null || userIds.isEmpty()) {
            return names;
        }
        for (AppUser user : userRepository.findAllById(userIds)) {
            names.put(user.getId(), user.getDisplayName());
        }
        return names;
    }

    private static String nameOf(Map<Long, String> names, Long userId) {
        if (userId == null) {
            return "未指派";
        }
        return names.getOrDefault(userId, "用户" + userId);
    }

    private static boolean inRange(Instant value, Instant from, Instant to) {
        return value != null && !value.isBefore(from) && value.isBefore(to);
    }

    private static void appendLine(StringBuilder builder, String line) {
        if (builder.length() < 2000) {
            builder.append(line).append('\n');
        }
    }

    private static String orEmpty(StringBuilder builder) {
        return builder.length() == 0 ? "- 无\n" : builder.toString();
    }

    private static BigDecimal toDecimal(Object value) {
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue());
        }
        return BigDecimal.ZERO;
    }

    private static String messageOf(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }
}
