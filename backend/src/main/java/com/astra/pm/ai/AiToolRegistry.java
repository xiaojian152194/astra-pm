package com.astra.pm.ai;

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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 契约里的 11 个 function calling 工具。
 * 每个 handler 内部先用 MembershipService 校验当前用户与工作区，模型无法越权；
 * 工具定义按请求构建（ToolContext 绑定当次请求的 workspaceId/userId），因此不会被并发串号。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiToolRegistry {

    private final MembershipService membershipService;
    private final MembershipRepository membershipRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final CommentRepository commentRepository;
    private final WorklogRepository worklogRepository;
    private final UserRepository userRepository;
    private final AiToolActions actions;
    private final AiKbBridge kbBridge;
    private final ObjectMapper objectMapper;

    private final Map<String, JsonNode> schemaCache = new ConcurrentHashMap<>();

    public record ToolDef(String name, String description, JsonNode parameters, Function<JsonNode, Object> handler) {
    }

    public record ToolContext(Long workspaceId, Long userId, Long projectId, List<String> kbIds) {
    }

    public ToolDef find(List<ToolDef> tools, String name) {
        if (tools == null || name == null) {
            return null;
        }
        for (ToolDef def : tools) {
            if (def.name().equals(name)) {
                return def;
            }
        }
        return null;
    }

    // ==== 工具定义 ====

    private static final String SCHEMA_LIST_PROJECTS = """
            {"type":"object","properties":{
              "keyword":{"type":"string","description":"按项目名称或项目编号过滤，可省略"}
            }}""";

    private static final String SCHEMA_PROJECT_SUMMARY = """
            {"type":"object","properties":{
              "projectId":{"type":"integer","description":"项目 id，省略时使用当前对话绑定的项目"}
            }}""";

    private static final String SCHEMA_LIST_TASKS = """
            {"type":"object","properties":{
              "projectId":{"type":"integer","description":"项目 id，省略表示全工作区"},
              "status":{"type":"string","enum":["TODO","IN_PROGRESS","REVIEW","DONE","CANCELLED"]},
              "assigneeId":{"type":"integer","description":"负责人用户 id"},
              "assigneeName":{"type":"string","description":"负责人姓名或邮箱，与 assigneeId 二选一"},
              "mine":{"type":"boolean","description":"只看我负责的任务"},
              "keyword":{"type":"string","description":"标题或任务编号关键词"},
              "limit":{"type":"integer","description":"最多返回条数，默认 20，最大 50"}
            }}""";

    private static final String SCHEMA_SEARCH_TASKS = """
            {"type":"object","properties":{
              "keyword":{"type":"string","description":"标题或任务编号关键词，必填"},
              "limit":{"type":"integer","description":"最多返回条数，默认 15"}
            },"required":["keyword"]}""";

    private static final String SCHEMA_GET_TASK = """
            {"type":"object","properties":{
              "taskId":{"type":"integer","description":"任务 id"}
            },"required":["taskId"]}""";

    private static final String SCHEMA_CREATE_TASK = """
            {"type":"object","properties":{
              "projectId":{"type":"integer","description":"项目 id，省略时使用当前对话绑定的项目"},
              "title":{"type":"string","description":"任务标题，必填"},
              "description":{"type":"string"},
              "status":{"type":"string","enum":["TODO","IN_PROGRESS","REVIEW","DONE","CANCELLED"]},
              "priority":{"type":"string","enum":["LOW","MEDIUM","HIGH","URGENT"]},
              "type":{"type":"string","enum":["TASK","BUG","STORY","EPIC"]},
              "assigneeId":{"type":"integer"},
              "assigneeName":{"type":"string","description":"负责人姓名或邮箱，与 assigneeId 二选一"},
              "parentId":{"type":"integer","description":"父任务 id，用于建子任务"},
              "startDate":{"type":"string","description":"开始日期 yyyy-MM-dd"},
              "dueDate":{"type":"string","description":"截止日期 yyyy-MM-dd"},
              "estimateHours":{"type":"number","description":"预估工时，单位小时"}
            },"required":["title"]}""";

    private static final String SCHEMA_UPDATE_TASK = """
            {"type":"object","properties":{
              "taskId":{"type":"integer","description":"任务 id，必填"},
              "title":{"type":"string"},
              "description":{"type":"string"},
              "status":{"type":"string","enum":["TODO","IN_PROGRESS","REVIEW","DONE","CANCELLED"]},
              "priority":{"type":"string","enum":["LOW","MEDIUM","HIGH","URGENT"]},
              "type":{"type":"string","enum":["TASK","BUG","STORY","EPIC"]},
              "assigneeId":{"type":"integer"},
              "assigneeName":{"type":"string"},
              "parentId":{"type":"integer"},
              "startDate":{"type":"string","description":"yyyy-MM-dd"},
              "dueDate":{"type":"string","description":"yyyy-MM-dd"},
              "estimateHours":{"type":"number"}
            },"required":["taskId"]}""";

    private static final String SCHEMA_ASSIGN_TASK = """
            {"type":"object","properties":{
              "taskId":{"type":"integer","description":"任务 id，必填"},
              "assigneeId":{"type":"integer","description":"新负责人用户 id；不传且不传 assigneeName 表示取消指派"},
              "assigneeName":{"type":"string","description":"新负责人姓名或邮箱"}
            },"required":["taskId"]}""";

    private static final String SCHEMA_ADD_COMMENT = """
            {"type":"object","properties":{
              "taskId":{"type":"integer","description":"任务 id，必填"},
              "content":{"type":"string","description":"评论内容，必填"}
            },"required":["taskId","content"]}""";

    private static final String SCHEMA_TEAM_WORKLOAD = """
            {"type":"object","properties":{
              "projectId":{"type":"integer","description":"项目 id，省略表示全工作区"},
              "from":{"type":"string","description":"统计开始日期 yyyy-MM-dd，默认 14 天前"},
              "to":{"type":"string","description":"统计结束日期 yyyy-MM-dd，默认今天"}
            }}""";

    private static final String SCHEMA_KB_SEARCH = """
            {"type":"object","properties":{
              "query":{"type":"string","description":"检索问题，必填"},
              "kbIds":{"type":"array","items":{"type":"string"},"description":"知识库 id 列表，省略时用工作区/项目已绑定的知识库"},
              "matchCount":{"type":"integer","description":"返回片段数，默认 5，最大 20"}
            },"required":["query"]}""";

    public List<ToolDef> toolsFor(ToolContext context) {
        return List.of(
                new ToolDef("list_projects",
                        "列出当前工作区的项目（含任务数、完成数、进度）。需要先知道 projectId 时用它。",
                        schema(SCHEMA_LIST_PROJECTS), args -> listProjects(context, args)),
                new ToolDef("get_project_summary",
                        "查看单个项目的概况：各状态任务数、逾期数、进度、临期任务。",
                        schema(SCHEMA_PROJECT_SUMMARY), args -> projectSummary(context, args)),
                new ToolDef("list_tasks",
                        "按项目/状态/负责人/关键词列任务，返回任务编号、标题、状态、负责人、截止日期。",
                        schema(SCHEMA_LIST_TASKS), args -> listTasks(context, args)),
                new ToolDef("search_tasks",
                        "在工作区内按标题或任务编号搜索任务（跨项目）。",
                        schema(SCHEMA_SEARCH_TASKS), args -> searchTasks(context, args)),
                new ToolDef("get_task",
                        "查看单个任务详情，含子任务、评论、工时记录。",
                        schema(SCHEMA_GET_TASK), args -> getTask(context, args)),
                new ToolDef("create_task",
                        "新建任务，直接落库并返回新任务编号。用户明确要求建任务时才调用。",
                        schema(SCHEMA_CREATE_TASK), args -> createTask(context, args)),
                new ToolDef("update_task",
                        "修改任务字段（标题、描述、状态、优先级、类型、负责人、日期、工时）。",
                        schema(SCHEMA_UPDATE_TASK), args -> updateTask(context, args)),
                new ToolDef("assign_task",
                        "指派/转派任务给某个成员，不传负责人则取消指派。",
                        schema(SCHEMA_ASSIGN_TASK), args -> assignTask(context, args)),
                new ToolDef("add_comment",
                        "在任务下添加评论（会记录活动流）。",
                        schema(SCHEMA_ADD_COMMENT), args -> addComment(context, args)),
                new ToolDef("team_workload",
                        "统计成员在时间窗内的工时与在手任务数，用来判断负载是否失衡。",
                        schema(SCHEMA_TEAM_WORKLOAD), args -> teamWorkload(context, args)),
                new ToolDef("kb_search",
                        "在绑定的知识库里做语义检索，返回带引用的片段。知识库未连接时返回空数组。",
                        schema(SCHEMA_KB_SEARCH), args -> kbSearch(context, args)));
    }

    private JsonNode schema(String json) {
        return schemaCache.computeIfAbsent(json, key -> {
            try {
                return objectMapper.readTree(key);
            } catch (Exception e) {
                return objectMapper.createObjectNode().put("type", "object").putObject("properties");
            }
        });
    }

    // ==== 只读工具 ====

    private Object listProjects(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        String keyword = lower(text(args, "keyword"));
        int limit = limit(args, 20);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Project project : projectRepository.findByWorkspaceIdAndArchivedFalseOrderByCreatedAtDesc(ctx.workspaceId())) {
            if (keyword != null
                    && !lower(project.getName()).contains(keyword)
                    && !lower(project.getProjectKey()).contains(keyword)) {
                continue;
            }
            if (out.size() >= limit) {
                break;
            }
            long total = taskRepository.countByProjectIdAndArchivedFalse(project.getId());
            long done = taskRepository.countByProjectIdAndStatusAndArchivedFalse(project.getId(), TaskStatus.DONE);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", project.getId());
            item.put("name", project.getName());
            item.put("projectKey", project.getProjectKey());
            item.put("status", project.getStatus());
            item.put("dueDate", project.getDueDate());
            item.put("taskCount", total);
            item.put("doneCount", done);
            item.put("progress", total <= 0 ? 0 : (int) (done * 100 / total));
            out.add(item);
        }
        return out;
    }

    private Object projectSummary(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        Long projectId = firstNonNull(longOrNull(args, "projectId"), ctx.projectId());
        if (projectId == null) {
            throw ApiException.badRequest("请先指定 projectId，或先调用 list_projects");
        }
        Project project = requireProject(ctx.workspaceId(), projectId);
        List<Task> tasks = taskRepository.findByProjectIdAndArchivedFalseOrderByBoardRankAsc(projectId);
        Map<Long, String> names = userNameMap(assigneeIds(tasks));

        Map<String, Integer> byStatus = new LinkedHashMap<>();
        for (TaskStatus status : TaskStatus.values()) {
            byStatus.put(status.name(), 0);
        }
        LocalDate today = LocalDate.now();
        int done = 0;
        int overdue = 0;
        BigDecimal estimate = BigDecimal.ZERO;
        List<Map<String, Object>> urgent = new ArrayList<>();
        for (Task task : tasks) {
            byStatus.merge(task.getStatus().name(), 1, Integer::sum);
            if (task.getStatus() == TaskStatus.DONE) {
                done++;
            }
            if (task.getEstimateHours() != null) {
                estimate = estimate.add(task.getEstimateHours());
            }
            boolean open = task.getStatus() != TaskStatus.DONE && task.getStatus() != TaskStatus.CANCELLED;
            if (open && task.getDueDate() != null && task.getDueDate().isBefore(today)) {
                overdue++;
            }
            if (open && task.getDueDate() != null && urgent.size() < 10) {
                urgent.add(brief(task, names));
            }
        }
        int total = tasks.size();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", project.getId());
        out.put("name", project.getName());
        out.put("projectKey", project.getProjectKey());
        out.put("status", project.getStatus());
        out.put("dueDate", project.getDueDate());
        out.put("total", total);
        out.put("done", done);
        out.put("overdue", overdue);
        out.put("progress", total <= 0 ? 0 : done * 100 / total);
        out.put("estimateHours", estimate);
        out.put("byStatus", byStatus);
        out.put("openTasks", urgent);
        return out;
    }

    private Object listTasks(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        Long projectId = firstNonNull(longOrNull(args, "projectId"), ctx.projectId());
        if (projectId != null) {
            requireProject(ctx.workspaceId(), projectId);
        }
        TaskStatus status = statusOrNull(text(args, "status"));
        Long assigneeId = bool(args, "mine")
                ? ctx.userId()
                : resolveUser(ctx.workspaceId(), longOrNull(args, "assigneeId"), text(args, "assigneeName"));
        List<Task> tasks = queryTasks(ctx.workspaceId(), projectId, status, assigneeId,
                text(args, "keyword"), limit(args, 20));
        return briefs(tasks);
    }

    private Object searchTasks(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        String keyword = requiredText(args, "keyword");
        int limit = limit(args, 15);
        List<Task> tasks = taskRepository.search(ctx.workspaceId(), keyword,
                PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "updatedAt")));
        if (ctx.projectId() != null) {
            tasks = tasks.stream().filter(t -> ctx.projectId().equals(t.getProjectId())).toList();
        }
        Map<Long, String> names = userNameMap(assigneeIds(tasks));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Task task : tasks) {
            if (out.size() >= limit) {
                break;
            }
            out.add(brief(task, names));
        }
        return out;
    }

    private Object getTask(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        Long taskId = requiredLong(args, "taskId");
        Task task = taskRepository.findByIdAndWorkspaceId(taskId, ctx.workspaceId())
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
        Set<Long> userIds = new LinkedHashSet<>();
        if (task.getAssigneeId() != null) {
            userIds.add(task.getAssigneeId());
        }
        if (task.getReporterId() != null) {
            userIds.add(task.getReporterId());
        }
        Map<Long, String> names = userNameMap(userIds);

        Map<String, Object> out = brief(task, names);
        out.put("description", task.getDescription());
        out.put("projectId", task.getProjectId());
        out.put("startDate", task.getStartDate());
        out.put("reporterName", names.get(task.getReporterId()));
        out.put("boardRank", task.getBoardRank());
        out.put("completedAt", task.getCompletedAt());
        out.put("lastActivityAt", task.getLastActivityAt());

        List<Map<String, Object>> children = new ArrayList<>();
        for (Task child : taskRepository.findByParentIdOrderByCreatedAtAsc(taskId)) {
            children.add(brief(child, names));
        }
        out.put("children", children);

        List<Comment> comments = commentRepository.findByTaskIdOrderByCreatedAtAsc(taskId);
        Map<Long, String> commentAuthors = new HashMap<>(names);
        Set<Long> authorIds = new LinkedHashSet<>();
        for (Comment comment : comments) {
            authorIds.add(comment.getAuthorId());
        }
        commentAuthors.putAll(userNameMap(authorIds));
        List<Map<String, Object>> commentItems = new ArrayList<>();
        int startIndex = Math.max(0, comments.size() - 10);
        for (int i = startIndex; i < comments.size(); i++) {
            Comment comment = comments.get(i);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("authorName", commentAuthors.get(comment.getAuthorId()));
            item.put("content", comment.getContent());
            item.put("createdAt", comment.getCreatedAt());
            commentItems.add(item);
        }
        out.put("comments", commentItems);

        List<Worklog> worklogs = worklogRepository.findByTaskIdOrderByWorkDateDesc(taskId);
        Map<Long, String> worklogUsers = new HashMap<>(names);
        Set<Long> worklogUserIds = new LinkedHashSet<>();
        for (Worklog worklog : worklogs) {
            worklogUserIds.add(worklog.getUserId());
        }
        worklogUsers.putAll(userNameMap(worklogUserIds));
        BigDecimal spent = BigDecimal.ZERO;
        List<Map<String, Object>> worklogItems = new ArrayList<>();
        for (Worklog worklog : worklogs) {
            spent = spent.add(worklog.getHours() == null ? BigDecimal.ZERO : worklog.getHours());
            if (worklogItems.size() < 10) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("userName", worklogUsers.get(worklog.getUserId()));
                item.put("hours", worklog.getHours());
                item.put("workDate", worklog.getWorkDate());
                item.put("note", worklog.getNote());
                worklogItems.add(item);
            }
        }
        out.put("spentHours", spent);
        out.put("worklogs", worklogItems);
        return out;
    }

    // ==== 写工具 ====

    private Object createTask(ToolContext ctx, JsonNode args) {
        membershipService.requireEditable(ctx.workspaceId(), ctx.userId());
        Long projectId = firstNonNull(longOrNull(args, "projectId"), ctx.projectId());
        if (projectId == null) {
            throw ApiException.badRequest("缺少 projectId：请先调用 list_projects 确认项目");
        }
        String title = requiredText(args, "title");
        Long assigneeId = resolveUser(ctx.workspaceId(), longOrNull(args, "assigneeId"), text(args, "assigneeName"));
        AiToolActions.NewTask input = new AiToolActions.NewTask(
                title,
                text(args, "description"),
                statusOrNull(text(args, "status")),
                priorityOrNull(text(args, "priority")),
                typeOrNull(text(args, "type")),
                assigneeId,
                longOrNull(args, "parentId"),
                dateOrNull(text(args, "startDate")),
                dateOrNull(text(args, "dueDate")),
                decimalOrNull(args, "estimateHours"));
        Task task = actions.create(ctx.workspaceId(), ctx.userId(), projectId, input);
        Map<String, Object> out = brief(task, userNameMap(assigneeIds(List.of(task))));
        out.put("created", true);
        out.put("projectId", projectId);
        return out;
    }

    private Object updateTask(ToolContext ctx, JsonNode args) {
        membershipService.requireEditable(ctx.workspaceId(), ctx.userId());
        Long taskId = requiredLong(args, "taskId");
        Long assigneeId = resolveUser(ctx.workspaceId(), longOrNull(args, "assigneeId"), text(args, "assigneeName"));
        AiToolActions.TaskPatch patch = new AiToolActions.TaskPatch(
                text(args, "title"),
                text(args, "description"),
                statusOrNull(text(args, "status")),
                priorityOrNull(text(args, "priority")),
                typeOrNull(text(args, "type")),
                assigneeId,
                longOrNull(args, "parentId"),
                dateOrNull(text(args, "startDate")),
                dateOrNull(text(args, "dueDate")),
                decimalOrNull(args, "estimateHours"));
        Task task = actions.update(ctx.workspaceId(), ctx.userId(), taskId, patch);
        Map<String, Object> out = brief(task, userNameMap(assigneeIds(List.of(task))));
        out.put("updated", true);
        return out;
    }

    private Object assignTask(ToolContext ctx, JsonNode args) {
        membershipService.requireEditable(ctx.workspaceId(), ctx.userId());
        Long taskId = requiredLong(args, "taskId");
        Long assigneeId = resolveUser(ctx.workspaceId(), longOrNull(args, "assigneeId"), text(args, "assigneeName"));
        Task task = actions.assign(ctx.workspaceId(), ctx.userId(), taskId, assigneeId);
        Map<String, Object> out = brief(task, userNameMap(assigneeIds(List.of(task))));
        out.put("assigned", assigneeId != null);
        return out;
    }

    private Object addComment(ToolContext ctx, JsonNode args) {
        membershipService.requireEditable(ctx.workspaceId(), ctx.userId());
        Long taskId = requiredLong(args, "taskId");
        String content = requiredText(args, "content");
        Comment comment = actions.comment(ctx.workspaceId(), ctx.userId(), taskId, content);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", comment.getId());
        out.put("taskId", taskId);
        out.put("content", comment.getContent());
        out.put("created", true);
        return out;
    }

    // ==== 统计 / 知识库 ====

    private Object teamWorkload(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        Long projectId = firstNonNull(longOrNull(args, "projectId"), ctx.projectId());
        if (projectId != null) {
            requireProject(ctx.workspaceId(), projectId);
        }
        LocalDate to = firstNonNull(dateOrNull(text(args, "to")), LocalDate.now());
        LocalDate from = firstNonNull(dateOrNull(text(args, "from")), to.minusDays(13));

        List<Membership> memberships = membershipRepository.findByWorkspaceId(ctx.workspaceId());
        List<Long> userIds = new ArrayList<>();
        for (Membership membership : memberships) {
            userIds.add(membership.getUserId());
        }
        Map<Long, String> names = userNameMap(userIds);

        Map<Long, BigDecimal> hours = new LinkedHashMap<>();
        for (Long userId : userIds) {
            hours.put(userId, BigDecimal.ZERO);
        }
        if (projectId != null) {
            for (Object[] row : worklogRepository.sumHoursByUser(projectId, from, to)) {
                Long userId = toLong(row[0]);
                if (userId != null) {
                    hours.put(userId, toDecimal(row[1]));
                }
            }
        } else {
            for (Long userId : userIds) {
                BigDecimal sum = BigDecimal.ZERO;
                for (Worklog worklog : worklogRepository.findByUserIdAndWorkDateBetween(userId, from, to)) {
                    if (worklog.getHours() != null) {
                        sum = sum.add(worklog.getHours());
                    }
                }
                hours.put(userId, sum);
            }
        }

        Map<Long, Integer> open = new HashMap<>();
        Map<Long, Integer> overdue = new HashMap<>();
        LocalDate today = LocalDate.now();
        for (Task task : queryTasks(ctx.workspaceId(), projectId, null, null, null, 200)) {
            if (task.getAssigneeId() == null) {
                continue;
            }
            if (task.getStatus() == TaskStatus.DONE || task.getStatus() == TaskStatus.CANCELLED) {
                continue;
            }
            open.merge(task.getAssigneeId(), 1, Integer::sum);
            if (task.getDueDate() != null && task.getDueDate().isBefore(today)) {
                overdue.merge(task.getAssigneeId(), 1, Integer::sum);
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (Long userId : userIds) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", userId);
            item.put("userName", names.get(userId));
            item.put("hours", hours.getOrDefault(userId, BigDecimal.ZERO));
            item.put("openTasks", open.getOrDefault(userId, 0));
            item.put("overdueTasks", overdue.getOrDefault(userId, 0));
            out.add(item);
        }
        return out;
    }

    private Object kbSearch(ToolContext ctx, JsonNode args) {
        membershipService.require(ctx.workspaceId(), ctx.userId());
        String query = requiredText(args, "query");
        int matchCount = matchCount(args, 5);
        List<String> kbIds = new ArrayList<>();
        JsonNode idsNode = args == null ? null : args.get("kbIds");
        if (idsNode != null && idsNode.isArray()) {
            for (JsonNode id : idsNode) {
                if (id.isTextual() && !id.asText().isBlank()) {
                    kbIds.add(id.asText());
                }
            }
        }
        if (kbIds.isEmpty() && ctx.kbIds() != null) {
            // 请求体里带的知识库范围优先于"未指定"，方便前端锁定检索范围
            kbIds.addAll(ctx.kbIds());
        }
        return kbBridge.search(ctx.workspaceId(), ctx.projectId(), kbIds, query, matchCount);
    }

    // ==== 查询与数据整理 ====

    public List<Task> queryTasks(Long workspaceId, Long projectId, TaskStatus status, Long assigneeId,
                                 String keyword, int limit) {
        String kw = lower(keyword);
        Specification<Task> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("workspaceId"), workspaceId));
            predicates.add(cb.isFalse(root.get("archived")));
            if (projectId != null) {
                predicates.add(cb.equal(root.get("projectId"), projectId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (assigneeId != null) {
                predicates.add(cb.equal(root.get("assigneeId"), assigneeId));
            }
            if (kw != null) {
                String like = "%" + kw + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), like),
                        cb.like(cb.lower(root.get("taskKey")), like)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        int size = Math.max(1, Math.min(limit, 200));
        Page<Task> page = taskRepository.findAll(spec,
                PageRequest.of(0, size, Sort.by(Sort.Direction.ASC, "boardRank")));
        return page.getContent();
    }

    private Project requireProject(Long workspaceId, Long projectId) {
        return projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("项目不存在或不在当前工作区"));
    }

    private List<Map<String, Object>> briefs(List<Task> tasks) {
        Map<Long, String> names = userNameMap(assigneeIds(tasks));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Task task : tasks) {
            out.add(brief(task, names));
        }
        return out;
    }

    private Map<String, Object> brief(Task task, Map<Long, String> names) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", task.getId());
        item.put("taskKey", task.getTaskKey());
        item.put("title", task.getTitle());
        item.put("status", task.getStatus());
        item.put("priority", task.getPriority());
        item.put("type", task.getType());
        item.put("parentId", task.getParentId());
        item.put("projectId", task.getProjectId());
        item.put("assigneeId", task.getAssigneeId());
        item.put("assigneeName", task.getAssigneeId() == null ? null : names.get(task.getAssigneeId()));
        item.put("dueDate", task.getDueDate());
        item.put("estimateHours", task.getEstimateHours());
        return item;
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

    /** 模型常把负责人写成姓名，这里额外支持按显示名/邮箱解析成 userId */
    private Long resolveUser(Long workspaceId, Long userId, String userName) {
        if (userId != null) {
            return userId;
        }
        if (userName == null || userName.isBlank()) {
            return null;
        }
        String needle = userName.trim().toLowerCase();
        List<Long> memberIds = new ArrayList<>();
        for (Membership membership : membershipRepository.findByWorkspaceId(workspaceId)) {
            memberIds.add(membership.getUserId());
        }
        if (memberIds.isEmpty()) {
            return null;
        }
        Long containsMatch = null;
        for (AppUser user : userRepository.findAllById(memberIds)) {
            String displayName = lower(user.getDisplayName());
            String email = lower(user.getEmail());
            if (needle.equals(email) || needle.equals(displayName)) {
                return user.getId();
            }
            if (containsMatch == null && (displayName.contains(needle) || needle.contains(displayName))) {
                containsMatch = user.getId();
            }
        }
        return containsMatch;
    }

    // ==== 参数解析（模型给的 JSON 什么都可能缺，全部宽松处理） ====

    private String text(JsonNode args, String field) {
        if (args == null) {
            return null;
        }
        JsonNode node = args.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String value = node.isTextual() ? node.asText() : node.toString();
        return value == null || value.isBlank() || "null".equals(value) ? null : value.trim();
    }

    private String requiredText(JsonNode args, String field) {
        String value = text(args, field);
        if (value == null) {
            throw ApiException.badRequest("缺少必填参数: " + field);
        }
        return value;
    }

    private Long longOrNull(JsonNode args, String field) {
        if (args == null) {
            return null;
        }
        JsonNode node = args.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        if (node.isTextual()) {
            try {
                return Long.parseLong(node.asText().trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private Long requiredLong(JsonNode args, String field) {
        Long value = longOrNull(args, field);
        if (value == null) {
            throw ApiException.badRequest("缺少必填参数: " + field);
        }
        return value;
    }

    private boolean bool(JsonNode args, String field) {
        if (args == null) {
            return false;
        }
        JsonNode node = args.get(field);
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        return "true".equalsIgnoreCase(node.asText());
    }

    private int limit(JsonNode args, int fallback) {
        Long value = longOrNull(args, "limit");
        if (value == null) {
            return fallback;
        }
        return (int) Math.max(1, Math.min(value, 50));
    }

    private int matchCount(JsonNode args, int fallback) {
        Long value = longOrNull(args, "matchCount");
        if (value == null) {
            return fallback;
        }
        return (int) Math.max(1, Math.min(value, 20));
    }

    private LocalDate dateOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 10) {
            value = value.substring(0, 10);
        }
        try {
            return LocalDate.parse(value);
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal decimalOrNull(JsonNode args, String field) {
        if (args == null) {
            return null;
        }
        JsonNode node = args.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isTextual()) {
            try {
                return new BigDecimal(node.asText().trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private TaskStatus statusOrNull(String raw) {
        String value = upper(raw);
        if (value == null) {
            return null;
        }
        try {
            return TaskStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("status 只能是 TODO / IN_PROGRESS / REVIEW / DONE / CANCELLED");
        }
    }

    private TaskPriority priorityOrNull(String raw) {
        String value = upper(raw);
        if (value == null) {
            return null;
        }
        try {
            return TaskPriority.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("priority 只能是 LOW / MEDIUM / HIGH / URGENT");
        }
    }

    private TaskType typeOrNull(String raw) {
        String value = upper(raw);
        if (value == null) {
            return null;
        }
        try {
            return TaskType.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("type 只能是 TASK / BUG / STORY / EPIC");
        }
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase();
    }

    private static String upper(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase();
    }

    private static <T> T firstNonNull(T first, T second) {
        return first != null ? first : second;
    }

    private static Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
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
}
