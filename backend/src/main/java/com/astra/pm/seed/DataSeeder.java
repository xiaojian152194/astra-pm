package com.astra.pm.seed;

import com.astra.pm.activity.Activity;
import com.astra.pm.activity.ActivityRepository;
import com.astra.pm.ai.AiConversation;
import com.astra.pm.ai.AiConversationRepository;
import com.astra.pm.ai.AiMessage;
import com.astra.pm.ai.AiMessageRepository;
import com.astra.pm.ai.AiUsage;
import com.astra.pm.ai.AiUsageRepository;
import com.astra.pm.common.BaseEntity;
import com.astra.pm.milestone.Milestone;
import com.astra.pm.milestone.MilestoneRepository;
import com.astra.pm.milestone.Sprint;
import com.astra.pm.milestone.SprintRepository;
import com.astra.pm.notification.Notification;
import com.astra.pm.notification.NotificationRepository;
import com.astra.pm.project.Project;
import com.astra.pm.project.ProjectMember;
import com.astra.pm.project.ProjectMemberRepository;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.project.ProjectRole;
import com.astra.pm.project.ProjectStatus;
import com.astra.pm.task.Comment;
import com.astra.pm.task.CommentRepository;
import com.astra.pm.task.Label;
import com.astra.pm.task.LabelRepository;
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
import com.astra.pm.workspace.Workspace;
import com.astra.pm.workspace.WorkspaceRepository;
import com.astra.pm.workspace.WorkspaceRole;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.astra.pm.task.TaskPriority.HIGH;
import static com.astra.pm.task.TaskPriority.LOW;
import static com.astra.pm.task.TaskPriority.MEDIUM;
import static com.astra.pm.task.TaskPriority.URGENT;
import static com.astra.pm.task.TaskStatus.CANCELLED;
import static com.astra.pm.task.TaskStatus.DONE;
import static com.astra.pm.task.TaskStatus.IN_PROGRESS;
import static com.astra.pm.task.TaskStatus.REVIEW;
import static com.astra.pm.task.TaskStatus.TODO;
import static com.astra.pm.task.TaskType.BUG;
import static com.astra.pm.task.TaskType.STORY;
import static com.astra.pm.task.TaskType.TASK;

/**
 * 演示种子数据。仅在 app_user 表为空时执行一次（同时各实体都做了存在性判断，重复启动不会重复插入）。
 *
 * <p>只依赖 Repository 与实体 setter，不依赖任何业务 Service，避免与其它模块的实现顺序耦合。</p>
 *
 * <p>所有日期都相对 {@link LocalDate#now()} 生成，保证"今天"打开页面就能看到逾期任务、
 * 本周到期任务、近 30 天工时与活动流。</p>
 */
@Slf4j
@Component
@Order(1)
@ConditionalOnProperty(name = "astra.seed.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

    /** 内置管理员账号（自助注册已关闭，账号只能由管理员创建） */
    private static final String ADMIN_EMAIL = "admin@inspur.com";
    private static final String ADMIN_PASSWORD = "bsp@1&BSP@2";
    /** 其余演示账号的统一初始密码 */
    private static final String DEMO_PASSWORD = "Inspur@2026";
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private static final String[] COMMENTS = {
            "接口字段按方案 A 定稿，我这边今天就能提测。",
            "压测环境已经就绪，QPS 打到 1200 时 P99 有抖动，正在排查慢调用。",
            "需求里少了「转人工」的兜底逻辑，建议补一版再评审。",
            "已经合到 develop 分支，麻烦帮忙回归一下列表分页。",
            "这个改动会影响灰度中的 2.0 用户，建议放到下个迭代。",
            "看板的数据源换成新的指标表了，取数逻辑今天更新。",
            "设计稿有更新，空态和加载态多了 3 个状态。",
            "后端已经加好索引，慢查询从 1.8s 降到 220ms。",
            "验收标准补充一条：会话记录需要保留 180 天。",
            "我先开个临时分支处理线上报错，明天继续这个任务。",
            "埋点表结构确认了，今天下班前给到数据侧。",
            "这个任务阻塞在等测试环境，先挂起，环境好了我马上回来。"
    };

    private static final String[] WORKLOG_NOTES = {
            "联调接口与字段对齐", "修复线上问题", "需求评审与任务拆解", "补充单元测试",
            "数据核对与口径确认", "压测与性能复盘", "编写接口文档", "代码 review 与合并",
            "灰度验证", "排查告警"
    };

    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final MembershipRepository membershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final LabelRepository labelRepository;
    private final CommentRepository commentRepository;
    private final MilestoneRepository milestoneRepository;
    private final SprintRepository sprintRepository;
    private final WorklogRepository worklogRepository;
    private final ActivityRepository activityRepository;
    private final AiConversationRepository aiConversationRepository;
    private final AiMessageRepository aiMessageRepository;
    private final AiUsageRepository aiUsageRepository;
    private final NotificationRepository notificationRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            log.info("检测到已有用户数据，跳过演示种子数据初始化");
            return;
        }
        Seed seed = new Seed();
        seed.today = LocalDate.now();
        log.info("开始写入演示种子数据，基准日期 {}", seed.today);

        seed.users = seedUsers();
        seed.workspace = seedWorkspace(seed.users);
        seedLabels(seed);
        seedProjects(seed);
        seedMilestonesAndSprints(seed);
        seedTasks(seed);
        seedComments(seed);
        seedWorklogs(seed);
        seedActivities(seed);
        seedAi(seed);
        seedNotifications(seed);

        log.info("演示种子数据写入完成：用户 {} / 项目 {} / 任务 {} / 评论 {} / 工时 {} / 活动 {} / AI 会话 {}",
                userRepository.count(), projectRepository.count(), taskRepository.count(),
                commentRepository.count(), worklogRepository.count(), activityRepository.count(),
                aiConversationRepository.count());
        log.info("管理员账号：{}（登录后请尽快修改密码）", ADMIN_EMAIL);
        log.info("演示账号：pm@inspur.com / dev1@inspur.com / dev2@inspur.com / viewer@inspur.com，密码统一为 {}", DEMO_PASSWORD);
    }

    // ---------------------------------------------------------------- 用户 / 工作区

    private Users seedUsers() {
        AppUser admin = seedUser(ADMIN_EMAIL, "林远", "系统管理员", "#4F46E5", true, ADMIN_PASSWORD);
        AppUser pm = seedUser("pm@inspur.com", "陈曦", "项目经理", "#0EA5E9", false, DEMO_PASSWORD);
        AppUser dev1 = seedUser("dev1@inspur.com", "周野", "前端工程师", "#10B981", false, DEMO_PASSWORD);
        AppUser dev2 = seedUser("dev2@inspur.com", "苏沐", "后端工程师", "#8B5CF6", false, DEMO_PASSWORD);
        AppUser viewer = seedUser("viewer@inspur.com", "顾清", "产品顾问（只读）", "#F59E0B", false, DEMO_PASSWORD);
        return new Users(admin, pm, dev1, dev2, viewer);
    }

    private AppUser seedUser(String email, String displayName, String title, String avatarColor,
                             boolean systemAdmin, String rawPassword) {
        AppUser existing = userRepository.findByEmail(email).orElse(null);
        if (existing != null) {
            return existing;
        }
        AppUser user = new AppUser();
        user.setEmail(email);
        user.setDisplayName(displayName);
        user.setTitle(title);
        user.setAvatarColor(avatarColor);
        user.setSystemAdmin(systemAdmin);
        user.setEnabled(true);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        return userRepository.save(user);
    }

    private Workspace seedWorkspace(Users users) {
        Workspace workspace = workspaceRepository.findBySlug("xingzhou-tech").orElse(null);
        if (workspace == null) {
            workspace = new Workspace();
            workspace.setName("内蒙浪潮");
            workspace.setSlug(uniqueSlug("xingzhou-tech"));
            workspace.setDescription("内蒙浪潮 · 智能客服与数据中台产品线");
            workspace.setColor("#4F46E5");
            workspace.setOwnerId(users.admin().getId());
            workspace = workspaceRepository.save(workspace);
        }
        ensureMembership(workspace.getId(), users.admin(), WorkspaceRole.OWNER);
        ensureMembership(workspace.getId(), users.pm(), WorkspaceRole.PM);
        ensureMembership(workspace.getId(), users.dev1(), WorkspaceRole.MEMBER);
        ensureMembership(workspace.getId(), users.dev2(), WorkspaceRole.MEMBER);
        ensureMembership(workspace.getId(), users.viewer(), WorkspaceRole.VIEWER);
        return workspace;
    }

    private String uniqueSlug(String base) {
        String slug = base;
        int i = 1;
        while (workspaceRepository.existsBySlug(slug)) {
            slug = base + "-" + (++i);
        }
        return slug;
    }

    private void ensureMembership(Long workspaceId, AppUser user, WorkspaceRole role) {
        if (membershipRepository.findByWorkspaceIdAndUserId(workspaceId, user.getId()).isPresent()) {
            return;
        }
        Membership membership = new Membership();
        membership.setWorkspaceId(workspaceId);
        membership.setUserId(user.getId());
        membership.setRole(role);
        membershipRepository.save(membership);
    }

    // ---------------------------------------------------------------- 标签 / 项目

    private void seedLabels(Seed seed) {
        String[][] labels = {
                {"前端", "#0EA5E9"},
                {"后端", "#8B5CF6"},
                {"AI", "#EC4899"},
                {"紧急", "#EF4444"}
        };
        for (String[] row : labels) {
            Label label = labelRepository.findByWorkspaceIdAndName(seed.workspace.getId(), row[0]).orElseGet(() -> {
                Label created = new Label();
                created.setWorkspaceId(seed.workspace.getId());
                created.setName(row[0]);
                created.setColor(row[1]);
                return labelRepository.save(created);
            });
            seed.labels.put(row[0], label);
        }
    }

    private void seedProjects(Seed seed) {
        Users users = seed.users;
        Project ast = seedProject(seed, "智能客服平台", "AST", "#4F46E5", ProjectStatus.ACTIVE,
                seed.today.minusDays(60), seed.today.plusDays(45),
                "面向 B 端客户的智能客服工作台：会话接入、意图识别、智能回复与质检闭环。", users.pm());
        Project dmp = seedProject(seed, "数据中台重构", "DMP", "#0EA5E9", ProjectStatus.ACTIVE,
                seed.today.minusDays(34), seed.today.plusDays(90),
                "统一数据接入、建模与指标口径，替换历史报表链路，支撑实时分析。", users.pm());
        Project mob = seedProject(seed, "移动端 3.0", "MOB", "#10B981", ProjectStatus.ACTIVE,
                seed.today.minusDays(24), seed.today.plusDays(60),
                "App 3.0 首页信息流改版、性能优化与双端灰度发布。", users.pm());

        seed.projects.put("AST", ast);
        seed.projects.put("DMP", dmp);
        seed.projects.put("MOB", mob);

        for (Project project : List.of(ast, dmp, mob)) {
            ensureProjectMember(project.getId(), users.pm(), ProjectRole.LEAD);
            ensureProjectMember(project.getId(), users.dev1(), ProjectRole.MEMBER);
            ensureProjectMember(project.getId(), users.dev2(), ProjectRole.MEMBER);
            project.setLastActivityAt(past(seed.today.minusDays(1), 18));
            projectRepository.save(project);
        }
    }

    private Project seedProject(Seed seed, String name, String projectKey, String color, ProjectStatus status,
                                 LocalDate startDate, LocalDate dueDate, String description, AppUser owner) {
        Project existing = projectRepository.findByWorkspaceIdAndArchivedFalseOrderByCreatedAtDesc(seed.workspace.getId())
                .stream()
                .filter(p -> projectKey.equals(p.getProjectKey()))
                .findFirst()
                .orElse(null);
        if (existing != null) {
            return existing;
        }
        Project project = new Project();
        project.setWorkspaceId(seed.workspace.getId());
        project.setName(name);
        project.setProjectKey(projectKey);
        project.setDescription(description);
        project.setColor(color);
        project.setStatus(status);
        project.setOwnerId(owner.getId());
        project.setStartDate(startDate);
        project.setDueDate(dueDate);
        project.setTaskSeq(0L);
        return projectRepository.save(project);
    }

    private void ensureProjectMember(Long projectId, AppUser user, ProjectRole role) {
        if (projectMemberRepository.findByProjectIdAndUserId(projectId, user.getId()).isPresent()) {
            return;
        }
        ProjectMember member = new ProjectMember();
        member.setProjectId(projectId);
        member.setUserId(user.getId());
        member.setRole(role);
        projectMemberRepository.save(member);
    }

    // ---------------------------------------------------------------- 里程碑 / 迭代

    private void seedMilestonesAndSprints(Seed seed) {
        seedMilestone(seed, "AST", "客服工作台 v1.0", "工作台会话列表、快捷回复与质检看板整体上线",
                seed.today.plusDays(30), "PLANNED");
        seedMilestone(seed, "AST", "智能质检灰度", "质检规则引擎灰度到 20% 客户",
                seed.today.minusDays(4), "AT_RISK");
        seedMilestone(seed, "DMP", "数据接入完成", "业务库 + 日志链路全部接入 ODS 层",
                seed.today.plusDays(20), "PLANNED");
        seedMilestone(seed, "DMP", "指标口径评审", "与业务方完成 60 个核心指标口径确认",
                seed.today.minusDays(6), "DONE");
        seedMilestone(seed, "MOB", "iOS 提审", "3.0 首个版本提交 App Store 审核",
                seed.today.plusDays(15), "PLANNED");
        seedMilestone(seed, "MOB", "安卓灰度 10%", "安卓渠道灰度放量到 10% 用户",
                seed.today.plusDays(40), "PLANNED");

        seedSprint(seed, "AST", "Sprint 12 · 智能回复优化", "首响时间压到 3 秒内，意图路由准确率 ≥ 88%",
                seed.today.minusDays(6), seed.today.plusDays(8));
        seedSprint(seed, "DMP", "Sprint 5 · 准实时链路", "完成 DWD 建模与实时指标聚合作业联调",
                seed.today.minusDays(4), seed.today.plusDays(10));
        seedSprint(seed, "MOB", "Sprint 8 · 3.0 重构", "首页信息流改版与冷启动耗时下降 30%",
                seed.today.minusDays(2), seed.today.plusDays(12));
    }

    private Milestone seedMilestone(Seed seed, String projectKey, String name, String description,
                                     LocalDate dueDate, String status) {
        Project project = seed.projects.get(projectKey);
        Milestone milestone = milestoneRepository.findByProjectIdOrderByDueDateAsc(project.getId()).stream()
                .filter(m -> name.equals(m.getName()))
                .findFirst()
                .orElseGet(() -> {
                    Milestone created = new Milestone();
                    created.setProjectId(project.getId());
                    created.setName(name);
                    created.setDescription(description);
                    created.setDueDate(dueDate);
                    created.setStatus(status);
                    return milestoneRepository.save(created);
                });
        seed.milestones.put(projectKey + "|" + name, milestone);
        return milestone;
    }

    private Sprint seedSprint(Seed seed, String projectKey, String name, String goal,
                               LocalDate startDate, LocalDate endDate) {
        Project project = seed.projects.get(projectKey);
        Sprint sprint = sprintRepository.findByProjectIdOrderByStartDateDesc(project.getId()).stream()
                .filter(item -> name.equals(item.getName()))
                .findFirst()
                .orElseGet(() -> {
                    Sprint created = new Sprint();
                    created.setProjectId(project.getId());
                    created.setName(name);
                    created.setGoal(goal);
                    created.setStartDate(startDate);
                    created.setEndDate(endDate);
                    created.setStatus("ACTIVE");
                    return sprintRepository.save(created);
                });
        seed.sprints.put(projectKey, sprint);
        return sprint;
    }

    // ---------------------------------------------------------------- 任务

    private void seedTasks(Seed seed) {
        Users users = seed.users;
        Label frontend = seed.labels.get("前端");
        Label backend = seed.labels.get("后端");
        Label ai = seed.labels.get("AI");
        Label urgent = seed.labels.get("紧急");

        Project ast = seed.projects.get("AST");
        Project dmp = seed.projects.get("DMP");
        Project mob = seed.projects.get("MOB");
        Milestone astV1 = seed.milestones.get("AST|客服工作台 v1.0");
        Milestone astQa = seed.milestones.get("AST|智能质检灰度");
        Milestone dmpIngest = seed.milestones.get("DMP|数据接入完成");
        Milestone mobIos = seed.milestones.get("MOB|iOS 提审");

        seed.tasksByProject.put("AST", new ArrayList<>());
        seed.tasksByProject.put("DMP", new ArrayList<>());
        seed.tasksByProject.put("MOB", new ArrayList<>());

        // ============ 智能客服平台 AST：16 个任务 ============
        // 0 逾期；1 子任务；2 逾期；4/7/10 本周到期
        Task a1 = addTask(seed, ast, null, "接入在线客服会话网关", IN_PROGRESS, HIGH, STORY, users.dev2(),
                -12, -2, 16, backend, urgent);
        a1.setDescription("对接第三方客服网关，统一 WebSocket 与 HTTP 轮询两种接入方式，输出会话事件模型。");
        a1.setMilestoneId(astV1.getId());
        addTask(seed, ast, a1, "会话网关压测与容量评估", TODO, HIGH, TASK, users.dev2(), -6, 9, 8, backend);
        Task a3 = addTask(seed, ast, null, "智能回复意图路由", IN_PROGRESS, URGENT, STORY, users.dev2(),
                -8, -1, 20, backend, ai, urgent);
        a3.setDescription("基于会话上下文做多级意图路由，命中知识库时走检索增强回复，否则转人工。");
        a3.setMilestoneId(astQa.getId());
        addTask(seed, ast, null, "知识库检索召回优化", TODO, HIGH, TASK, users.dev2(), 2, 12, 12, ai, backend);
        Task a5 = addTask(seed, ast, null, "客服工作台会话列表重构", IN_PROGRESS, HIGH, STORY, users.dev1(),
                -10, 4, 18, frontend);
        a5.setDescription("会话列表改为虚拟滚动 + 增量拉取，支持未读、置顶与批量已读。");
        a5.setMilestoneId(astV1.getId());
        addTask(seed, ast, a5, "工作台暗色主题适配", TODO, LOW, TASK, users.dev1(), 3, 16, 5, frontend);
        Task a7 = addTask(seed, ast, null, "消息气泡组件虚拟滚动", DONE, MEDIUM, TASK, users.dev1(),
                -9, -5, 6, frontend);
        a7.setDescription("长会话（>2000 条）滚动掉帧问题治理，改用窗口化渲染。");
        addTask(seed, ast, null, "快捷回复模板管理页", REVIEW, MEDIUM, STORY, users.dev1(), -7, 2, 10, frontend);
        addTask(seed, ast, null, "质检规则配置后端接口", IN_PROGRESS, MEDIUM, STORY, users.dev2(),
                -6, 12, 12, backend);
        addTask(seed, ast, null, "质检结果看板", TODO, MEDIUM, STORY, users.dev1(), 5, 20, 14, frontend, ai);
        Task a11 = addTask(seed, ast, null, "对话数据脱敏策略", TODO, HIGH, TASK, users.dev2(), 0, 3, 8,
                backend, urgent);
        a11.setDescription("手机号、证件号、银行卡号在落库与检索前完成脱敏，需与法务确认保留口径。");
        addTask(seed, ast, null, "客服满意度评价回访", DONE, LOW, STORY, users.pm(), -20, -10, 6);
        addTask(seed, ast, null, "v1.0 上线发布清单与回滚预案", TODO, MEDIUM, TASK, users.pm(), 1, 14, 4);
        addTask(seed, ast, null, "线上慢查询治理", IN_PROGRESS, HIGH, BUG, users.dev2(), -5, 9, 9,
                backend, urgent);
        addTask(seed, ast, null, "坐席状态同步 Bug 修复", DONE, HIGH, BUG, users.dev1(), -14, -8, 4, frontend);
        addTask(seed, ast, null, "智能质检样例标注", TODO, MEDIUM, TASK, users.pm(), -2, 10, 6, ai);

        // ============ 数据中台重构 DMP：13 个任务 ============
        // 0 逾期；4 逾期；2/4 有子任务
        Task d1 = addTask(seed, dmp, null, "ODS 层接入 MySQL 业务库", IN_PROGRESS, HIGH, STORY, users.dev2(),
                -18, -3, 20, backend);
        d1.setDescription("全量 + 增量接入订单、客服、会员三套业务库，统一落到 ODS 贴源层。");
        d1.setMilestoneId(dmpIngest.getId());
        addTask(seed, dmp, null, "Binlog 采集组件选型验证", DONE, HIGH, TASK, users.dev2(), -22, -12, 8, backend);
        Task d3 = addTask(seed, dmp, null, "DWD 明细层建模", IN_PROGRESS, HIGH, STORY, users.dev2(),
                -10, 9, 24, backend);
        d3.setDescription("按主题域拆分事实表与维度表，补齐代理键与缓慢变化维处理。");
        addTask(seed, dmp, d3, "指标查询 API 分页优化", TODO, MEDIUM, TASK, users.dev2(), 4, 18, 6, backend);
        Task d4 = addTask(seed, dmp, null, "实时指标聚合 Flink 作业", TODO, URGENT, STORY, users.dev2(),
                -6, -1, 30, backend, urgent);
        d4.setDescription("窗口聚合 + 状态后端调优，目标端到端延迟 < 5s。");
        addTask(seed, dmp, d4, "数据质量监控告警", TODO, HIGH, STORY, users.dev2(), 6, 24, 16, backend, ai);
        addTask(seed, dmp, null, "指标体系文档梳理", REVIEW, MEDIUM, TASK, users.pm(), -9, 8, 8);
        addTask(seed, dmp, null, "报表导出 Excel 样式修正", DONE, LOW, BUG, users.dev1(), -13, -7, 3, frontend);
        addTask(seed, dmp, null, "中台管理后台权限模型", IN_PROGRESS, MEDIUM, STORY, users.dev1(),
                -7, 11, 12, frontend);
        addTask(seed, dmp, null, "血缘关系可视化原型", TODO, LOW, STORY, users.dev1(), 8, 30, 18, frontend);
        addTask(seed, dmp, null, "历史数据一次性迁移脚本", REVIEW, HIGH, TASK, users.dev2(), -5, 13, 10, backend);
        addTask(seed, dmp, null, "调度任务失败重试机制", DONE, MEDIUM, TASK, users.dev2(), -16, -6, 6, backend);
        addTask(seed, dmp, null, "数据中台一期验收材料", TODO, MEDIUM, TASK, users.pm(), 2, 22, 5);

        // ============ 移动端 3.0 MOB：13 个任务 ============
        // 0 逾期；0/3 有子任务
        Task m1 = addTask(seed, mob, null, "3.0 首页信息流改版", IN_PROGRESS, HIGH, STORY, users.dev1(),
                -14, -2, 20, frontend);
        m1.setDescription("首页改为双列信息流，支持骨架屏、下拉刷新与无限加载。");
        addTask(seed, mob, m1, "离线缓存策略", TODO, MEDIUM, STORY, users.dev1(), 3, 19, 12, frontend);
        addTask(seed, mob, null, "底部导航与手势冲突修复", DONE, HIGH, BUG, users.dev1(), -20, -9, 5, frontend);
        Task m3 = addTask(seed, mob, null, "React Native 升级到 0.74", IN_PROGRESS, HIGH, TASK, users.dev1(),
                -8, 10, 16, frontend, urgent);
        m3.setDescription("升级 RN 与手势库到 0.74，收敛三方库版本并回归核心页面。");
        addTask(seed, mob, m3, "埋点上报 SDK 升级", TODO, LOW, TASK, users.dev1(), 5, 21, 4, frontend);
        addTask(seed, mob, null, "推送通道接入（厂商通道）", TODO, HIGH, STORY, users.dev2(), 0, 12, 14, backend);
        addTask(seed, mob, null, "登录态与设备指纹", REVIEW, MEDIUM, TASK, users.dev2(), -4, 13, 8, backend);
        addTask(seed, mob, null, "崩溃率监控看板", TODO, MEDIUM, TASK, users.pm(), 7, 26, 6, ai);
        addTask(seed, mob, null, "深色模式样式回归", DONE, MEDIUM, BUG, users.dev1(), -12, -4, 3, frontend);
        addTask(seed, mob, null, "启动耗时优化（冷启动）", IN_PROGRESS, HIGH, TASK, users.dev1(),
                -6, 8, 10, frontend, urgent);
        Task m10 = addTask(seed, mob, null, "iOS 提审材料与隐私清单", TODO, HIGH, TASK, users.pm(),
                1, 14, 5, urgent);
        m10.setMilestoneId(mobIos.getId());
        addTask(seed, mob, null, "安卓灰度发布方案", TODO, MEDIUM, STORY, users.pm(), 9, 35, 8);
        addTask(seed, mob, null, "3.0 版本验收测试", REVIEW, HIGH, TASK, users.pm(), -3, 17, 10);

        // 让后续通过接口新建的任务编号从正确的位置继续
        for (Project project : seed.projects.values()) {
            project.setTaskSeq(seed.seqByProject.getOrDefault(project.getId(), 0L));
            projectRepository.save(project);
        }
    }

    /**
     * 新建任务；startOffset / dueOffset 为相对今天的偏移天数，估时为小时。
     */
    private Task addTask(Seed seed, Project project, Task parent, String title, TaskStatus status,
                         TaskPriority priority, TaskType type,
                         AppUser assignee, int startOffset, int dueOffset, double estimateHours, Label... labels) {
        long seq = seed.seqByProject.merge(project.getId(), 1L, Long::sum);

        Task task = new Task();
        task.setWorkspaceId(project.getWorkspaceId());
        task.setProjectId(project.getId());
        task.setParentId(parent == null ? null : parent.getId());
        task.setTaskKey(project.getProjectKey() + "-" + seq);
        task.setTitle(title);
        task.setStatus(status);
        task.setPriority(priority);
        task.setType(type);
        task.setReporterId(project.getOwnerId());
        if (assignee != null) {
            task.setAssigneeId(assignee.getId());
        }
        task.setStartDate(seed.today.plusDays(startOffset));
        task.setDueDate(seed.today.plusDays(dueOffset));
        task.setEstimateHours(BigDecimal.valueOf(estimateHours));
        task.setBoardRank(nextRank(seed, project.getId(), status));
        Sprint sprint = seed.sprints.get(project.getProjectKey());
        if (sprint != null && status != DONE && status != CANCELLED) {
            task.setSprintId(sprint.getId());
        }
        if (status == DONE) {
            task.setCompletedAt(past(task.getDueDate(), 18));
        }
        for (Label label : labels) {
            if (label != null) {
                task.getLabels().add(label);
            }
        }
        task.setLastActivityAt(past(seed.today.minusDays(Math.floorMod(seq, 6L) + 1), 17));

        Task saved = taskRepository.save(task);
        // @CreatedDate 只在 persist 时写入，这里覆盖为"过去"的时间，列表与活动流看起来更真实
        stampCreated(saved, past(saved.getStartDate(), 10));
        seed.tasksByProject.get(project.getProjectKey()).add(saved);
        return saved;
    }

    private int nextRank(Seed seed, Long projectId, TaskStatus status) {
        String key = projectId + "|" + status.name();
        int rank = seed.rankByColumn.getOrDefault(key, 0);
        seed.rankByColumn.put(key, rank + 1);
        return rank;
    }

    // ---------------------------------------------------------------- 评论

    private void seedComments(Seed seed) {
        List<Task> tasks = allTasks(seed);
        Users users = seed.users;
        List<AppUser> authors = List.of(users.pm(), users.dev1(), users.dev2());
        int[] pattern = {2, 0, 3, 1, 2, 1, 0, 3};
        for (int i = 0; i < tasks.size(); i++) {
            Task task = tasks.get(i);
            int count = pattern[i % pattern.length];
            for (int j = 0; j < count; j++) {
                AppUser author = (j == 0 && task.getAssigneeId() != null)
                        ? byId(users, task.getAssigneeId())
                        : authors.get((i + j) % authors.size());
                Comment comment = new Comment();
                comment.setTaskId(task.getId());
                comment.setAuthorId(author.getId());
                comment.setContent(COMMENTS[(i * 3 + j) % COMMENTS.length]);
                Comment saved = commentRepository.save(comment);
                stampCreated(saved, past(seed.today.minusDays(Math.floorMod(i + j * 2, 18)), 9 + ((i + j) % 9)));
            }
        }
    }

    // ---------------------------------------------------------------- 工时

    private void seedWorklogs(Seed seed) {
        List<Task> tasks = allTasks(seed);
        Map<Long, List<Task>> byAssignee = new HashMap<>();
        for (Task task : tasks) {
            if (task.getAssigneeId() == null || task.getStatus() == CANCELLED || task.getStatus() == TODO) {
                continue;
            }
            byAssignee.computeIfAbsent(task.getAssigneeId(), key -> new ArrayList<>()).add(task);
        }
        List<Long> rotation = List.of(seed.users.dev1().getId(), seed.users.dev2().getId(),
                seed.users.pm().getId());

        int created = 0;
        for (int day = 28; day >= 1; day--) {
            LocalDate workDate = seed.today.minusDays(day);
            DayOfWeek weekDay = workDate.getDayOfWeek();
            if (weekDay == DayOfWeek.SATURDAY || weekDay == DayOfWeek.SUNDAY) {
                continue;
            }
            for (int slot = 0; slot < 3; slot++) {
                Long userId = rotation.get(Math.floorMod(day + slot, rotation.size()));
                List<Task> pool = byAssignee.getOrDefault(userId, List.of());
                if (pool.isEmpty()) {
                    continue;
                }
                Task task = pool.get(Math.floorMod(day * 7 + slot * 3, pool.size()));
                if (task.getStartDate() != null && workDate.isBefore(task.getStartDate())) {
                    continue;
                }
                Worklog worklog = new Worklog();
                worklog.setWorkspaceId(seed.workspace.getId());
                worklog.setProjectId(task.getProjectId());
                worklog.setTaskId(task.getId());
                worklog.setUserId(userId);
                worklog.setHours(BigDecimal.valueOf(1.0 + Math.floorMod(day + slot * 5, 7) * 0.5));
                worklog.setWorkDate(workDate);
                worklog.setNote(WORKLOG_NOTES[Math.floorMod(day + slot, WORKLOG_NOTES.length)]);
                Worklog saved = worklogRepository.save(worklog);
                stampCreated(saved, past(workDate, 18));
                created++;
            }
        }
        log.info("已写入 {} 条工时记录（近 30 天）", created);
    }

    // ---------------------------------------------------------------- 活动流

    private void seedActivities(Seed seed) {
        Project ast = seed.projects.get("AST");
        Project dmp = seed.projects.get("DMP");
        Project mob = seed.projects.get("MOB");
        Task ast1 = task(seed, "AST", 0);
        Task ast3 = task(seed, "AST", 2);
        Task ast5 = task(seed, "AST", 4);
        Task ast7 = task(seed, "AST", 6);
        Task dmp1 = task(seed, "DMP", 0);
        Task dmp4 = task(seed, "DMP", 4);
        Task mob1 = task(seed, "MOB", 0);
        Task mob3 = task(seed, "MOB", 3);
        Task mob10 = task(seed, "MOB", 10);

        activity(seed, ast, null, seed.users.pm().getId(), "PROJECT_CREATED",
                "创建了项目「智能客服平台」", "{\"projectKey\":\"AST\"}", past(seed.today.minusDays(19), 10));
        activity(seed, dmp, null, seed.users.pm().getId(), "PROJECT_CREATED",
                "创建了项目「数据中台重构」", "{\"projectKey\":\"DMP\"}", past(seed.today.minusDays(18), 11));
        activity(seed, mob, null, seed.users.pm().getId(), "PROJECT_CREATED",
                "创建了项目「移动端 3.0」", "{\"projectKey\":\"MOB\"}", past(seed.today.minusDays(17), 14));
        activity(seed, null, null, seed.users.admin().getId(), "MEMBER_JOINED",
                "苏沐 加入了工作区「内蒙浪潮」", "{\"role\":\"MEMBER\"}", past(seed.today.minusDays(16), 9));
        activity(seed, ast, null, seed.users.pm().getId(), "MILESTONE_CREATED",
                "新增里程碑「客服工作台 v1.0」", "{\"dueDate\":\"" + seed.today.plusDays(30) + "\"}",
                past(seed.today.minusDays(15), 15));
        activity(seed, ast, null, seed.users.pm().getId(), "SPRINT_STARTED",
                "启动 Sprint 12 · 智能回复优化", "{\"sprint\":\"Sprint 12\"}",
                past(seed.today.minusDays(14), 10));
        activity(seed, ast, ast5, seed.users.pm().getId(), "TASK_CREATED",
                "新建任务 " + ast5.getTaskKey() + "「" + ast5.getTitle() + "」",
                "{\"status\":\"TODO\"}", past(seed.today.minusDays(13), 11));
        activity(seed, ast, ast1, seed.users.pm().getId(), "TASK_CREATED",
                "新建任务 " + ast1.getTaskKey() + "「" + ast1.getTitle() + "」",
                "{\"status\":\"TODO\"}", past(seed.today.minusDays(12), 9));
        activity(seed, ast, ast1, seed.users.pm().getId(), "TASK_UPDATED",
                "把 " + ast1.getTaskKey() + " 的预估工时调整为 16 小时", "{\"estimateHours\":16}",
                past(seed.today.minusDays(11), 16));
        activity(seed, ast, ast1, seed.users.dev2().getId(), "TASK_STATUS_CHANGED",
                "将 " + ast1.getTaskKey() + " 状态从 TODO 改为 IN_PROGRESS",
                "{\"from\":\"TODO\",\"to\":\"IN_PROGRESS\"}", past(seed.today.minusDays(10), 10));
        activity(seed, ast, ast3, seed.users.pm().getId(), "TASK_CREATED",
                "新建任务 " + ast3.getTaskKey() + "「" + ast3.getTitle() + "」",
                "{\"status\":\"TODO\"}", past(seed.today.minusDays(9), 14));
        activity(seed, ast, ast1, seed.users.dev2().getId(), "COMMENT_ADDED",
                "在 " + ast1.getTaskKey() + " 添加评论：压测环境已经就绪，QPS 打到 1200 时 P99 有抖动。",
                null, past(seed.today.minusDays(8), 17));
        activity(seed, ast, ast7, seed.users.dev1().getId(), "TASK_STATUS_CHANGED",
                "将 " + ast7.getTaskKey() + " 状态改为 DONE", "{\"from\":\"IN_PROGRESS\",\"to\":\"DONE\"}",
                past(seed.today.minusDays(7), 18));
        activity(seed, ast, ast5, seed.users.dev1().getId(), "COMMENT_ADDED",
                "在 " + ast5.getTaskKey() + " 添加评论：设计稿有更新，空态和加载态多了 3 个状态。",
                null, past(seed.today.minusDays(6), 11));
        activity(seed, dmp, dmp1, seed.users.pm().getId(), "TASK_CREATED",
                "新建任务 " + dmp1.getTaskKey() + "「" + dmp1.getTitle() + "」",
                "{\"status\":\"TODO\"}", past(seed.today.minusDays(5), 9));
        activity(seed, dmp, dmp4, seed.users.pm().getId(), "TASK_UPDATED",
                "把 " + dmp4.getTaskKey() + " 的优先级调整为 URGENT", "{\"priority\":\"URGENT\"}",
                past(seed.today.minusDays(4), 15));
        activity(seed, mob, mob3, seed.users.dev1().getId(), "TASK_STATUS_CHANGED",
                "将 " + mob3.getTaskKey() + " 状态从 TODO 改为 IN_PROGRESS",
                "{\"from\":\"TODO\",\"to\":\"IN_PROGRESS\"}", past(seed.today.minusDays(3), 10));
        activity(seed, mob, mob1, seed.users.dev1().getId(), "COMMENT_ADDED",
                "在 " + mob1.getTaskKey() + " 添加评论：首页改用窗口化渲染后滚动平均帧率回到 58。",
                null, past(seed.today.minusDays(2), 16));
        activity(seed, mob, mob10, seed.users.pm().getId(), "TASK_CREATED",
                "新建任务 " + mob10.getTaskKey() + "「" + mob10.getTitle() + "」",
                "{\"status\":\"TODO\"}", past(seed.today.minusDays(1), 11));
        activity(seed, dmp, dmp1, seed.users.dev2().getId(), "COMMENT_ADDED",
                "在 " + dmp1.getTaskKey() + " 添加评论：三套业务库已完成全量接入，增量链路在等权限审批。",
                null, past(seed.today, 9));
    }

    private Activity activity(Seed seed, Project project, Task task, Long actorId, String type,
                               String summary, String payload, Instant createdAt) {
        Activity activity = new Activity();
        activity.setWorkspaceId(seed.workspace.getId());
        activity.setProjectId(project == null ? null : project.getId());
        activity.setTaskId(task == null ? null : task.getId());
        activity.setActorId(actorId);
        activity.setType(type);
        activity.setSummary(summary);
        activity.setPayload(payload);
        Activity saved = activityRepository.save(activity);
        stampCreated(saved, createdAt);
        return saved;
    }

    // ---------------------------------------------------------------- AI 会话 / 用量

    private void seedAi(Seed seed) {
        Project ast = seed.projects.get("AST");
        Project dmp = seed.projects.get("DMP");

        AiConversation riskChat = new AiConversation();
        riskChat.setWorkspaceId(seed.workspace.getId());
        riskChat.setProjectId(ast.getId());
        riskChat.setUserId(seed.users.pm().getId());
        riskChat.setTitle("客服平台迭代风险巡检");
        AiConversation savedRisk = aiConversationRepository.save(riskChat);
        stampCreated(savedRisk, past(seed.today.minusDays(2), 10));

        message(seed, savedRisk, "user",
                "帮我看一下「智能客服平台」这个迭代的风险，重点看逾期任务和本周要交付的东西。", null, null,
                past(seed.today.minusDays(2), 10));
        message(seed, savedRisk, "assistant",
                "我拉取了项目概览：共 16 个任务，已完成 3 个，进行中 5 个，待办 7 个，评审中 1 个。"
                        + "逾期任务 2 个：「AST-1 接入在线客服会话网关」逾期 2 天、「AST-3 智能回复意图路由」逾期 1 天。"
                        + "本周到期 3 个：AST-5 会话列表重构、AST-8 快捷回复模板管理页、AST-11 对话数据脱敏策略。"
                        + "建议：先把 AST-3 的模型联调拆出来并行推进；AST-11 涉及手机号脱敏口径，需要法务今天给结论。",
                "[{\"name\":\"get_project_summary\",\"status\":\"done\"},"
                        + "{\"name\":\"list_tasks\",\"status\":\"done\",\"args\":{\"status\":\"TODO\"}}]",
                null, past(seed.today.minusDays(2), 10));
        message(seed, savedRisk, "user",
                "把 AST-3 拆成子任务，估时按 2 天一个粒度。", null, null, past(seed.today.minusDays(1), 9));
        message(seed, savedRisk, "assistant",
                "已按 2 天粒度给出拆解建议：① 意图标签体系梳理（8h，苏沐）② 路由规则引擎改造（16h，苏沐）"
                        + "③ 灰度对比实验与准确率复盘（12h，陈曦）。需要我直接写入项目吗？"
                        + "写入后父任务 AST-3 的估时会同步累加。",
                "[{\"name\":\"get_task\",\"status\":\"done\",\"args\":{\"taskKey\":\"AST-3\"}}]",
                null, past(seed.today.minusDays(1), 9));

        AiConversation workloadChat = new AiConversation();
        workloadChat.setWorkspaceId(seed.workspace.getId());
        workloadChat.setProjectId(dmp.getId());
        workloadChat.setUserId(seed.users.pm().getId());
        workloadChat.setTitle("本周团队工作量与周报");
        AiConversation savedWorkload = aiConversationRepository.save(workloadChat);
        stampCreated(savedWorkload, past(seed.today.minusDays(1), 15));

        message(seed, savedWorkload, "user", "这周大家的工时分布怎么样？有谁过载了吗？", null, null,
                past(seed.today.minusDays(1), 15));
        message(seed, savedWorkload, "assistant",
                "近 7 天工时合计约 37.5h：苏沐 14.5h、周野 12h、陈曦 11h，整体负载比较接近。"
                        + "但苏沐手上有 2 个逾期任务（DMP-1、DMP-5），建议把 DMP-3 DWD 明细层建模拆一部分给周野，避免单点阻塞。",
                "[{\"name\":\"team_workload\",\"status\":\"done\",\"args\":{\"range\":\"last7days\"}}]",
                null, past(seed.today.minusDays(1), 15));
        message(seed, savedWorkload, "user", "顺便生成本周的周报，按项目分组。", null, null, past(seed.today, 9));
        message(seed, savedWorkload, "assistant",
                "本周周报已生成：\n## 进展\n- 智能客服平台：完成消息气泡虚拟滚动；会话列表重构进入自测，剩余 2 天。\n"
                        + "- 数据中台重构：Binlog 选型验证通过；DWD 建模完成 60%。\n"
                        + "- 移动端 3.0：深色模式回归完成；冷启动优化进行中，耗时从 2.4s 降到 1.9s。\n"
                        + "## 风险\n- AST-11 脱敏口径未确认，阻塞 1 天。\n- DMP-5 实时聚合作业仍未开工，优先级已提到 URGENT。",
                "[{\"name\":\"weekly-report\",\"status\":\"done\"}]", null, past(seed.today, 9));

        // AI 用量，供 GET /ai/usage 演示
        seedUsage(seed, "chat", 1840, 620, 2400, past(seed.today.minusDays(6), 11));
        seedUsage(seed, "breakdown", 960, 480, 1800, past(seed.today.minusDays(5), 15));
        seedUsage(seed, "risk-scan", 1520, 700, 3100, past(seed.today.minusDays(4), 10));
        seedUsage(seed, "chat", 2210, 830, 2800, past(seed.today.minusDays(3), 16));
        seedUsage(seed, "weekly-report", 2680, 1240, 5200, past(seed.today.minusDays(1), 18));
        seedUsage(seed, "chat", 980, 410, 1900, past(seed.today, 9));
    }

    private void message(Seed seed, AiConversation conversation, String role, String content,
                         String toolCalls, String citations, Instant createdAt) {
        AiMessage message = new AiMessage();
        message.setConversationId(conversation.getId());
        message.setRole(role);
        message.setContent(content);
        message.setToolCalls(toolCalls);
        message.setCitations(citations);
        AiMessage saved = aiMessageRepository.save(message);
        stampCreated(saved, createdAt);
    }

    private void seedUsage(Seed seed, String kind, int promptTokens, int completionTokens,
                           long latencyMs, Instant createdAt) {
        AiUsage usage = new AiUsage();
        usage.setWorkspaceId(seed.workspace.getId());
        usage.setUserId(seed.users.pm().getId());
        usage.setKind(kind);
        usage.setModel("deepseek-chat");
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setLatencyMs(latencyMs);
        usage.setSuccess(true);
        AiUsage saved = aiUsageRepository.save(usage);
        stampCreated(saved, createdAt);
    }

    // ---------------------------------------------------------------- 通知

    private void seedNotifications(Seed seed) {
        notification(seed, seed.users.pm().getId(), "TASK_DUE_SOON",
                "AST-11 将在 3 天后到期", "对话数据脱敏策略 还未开始，建议今天确认口径。",
                false, past(seed.today.minusDays(1), 9));
        notification(seed, seed.users.dev2().getId(), "TASK_ASSIGNED",
                "陈曦 把 AST-11 指派给了你", "对话数据脱敏策略 · 预估 8 小时",
                false, past(seed.today.minusDays(1), 10));
        notification(seed, seed.users.dev1().getId(), "COMMENT_ADDED",
                "陈曦 在 MOB-4 评论了你", "RN 0.74 升级后记得回归手势库，别把返回手势改坏了。",
                true, past(seed.today.minusDays(2), 15));
        notification(seed, seed.users.pm().getId(), "TASK_OVERDUE",
                "2 个任务已逾期", "AST-1、AST-3 超过计划完成日期，请安排处理。",
                false, past(seed.today, 8));
    }

    private void notification(Seed seed, Long userId, String type, String title, String body,
                               boolean read, Instant createdAt) {
        Notification notification = new Notification();
        notification.setWorkspaceId(seed.workspace.getId());
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setBody(body);
        notification.setRead(read);
        Notification saved = notificationRepository.save(notification);
        stampCreated(saved, createdAt);
    }

    // ---------------------------------------------------------------- 工具方法

    private List<Task> allTasks(Seed seed) {
        List<Task> tasks = new ArrayList<>();
        for (List<Task> list : seed.tasksByProject.values()) {
            tasks.addAll(list);
        }
        return tasks;
    }

    private Task task(Seed seed, String projectKey, int index) {
        List<Task> list = seed.tasksByProject.get(projectKey);
        if (list == null || index >= list.size()) {
            throw new IllegalStateException("种子任务索引越界：" + projectKey + "[" + index + "]");
        }
        return list.get(index);
    }

    private AppUser byId(Users users, Long id) {
        return users.all().stream()
                .filter(user -> user.getId().equals(id))
                .findFirst()
                .orElse(users.pm());
    }

    private Instant at(LocalDate date, int hour) {
        return date.atTime(hour, 0).atZone(ZONE).toInstant();
    }

    /** 取一个不会晚于"现在"的时间点，避免种子数据出现未来时间。 */
    private Instant past(LocalDate date, int hour) {
        Instant candidate = at(date, hour);
        Instant limit = Instant.now().minus(1, ChronoUnit.MINUTES);
        return candidate.isAfter(limit) ? limit : candidate;
    }

    private <T extends BaseEntity> T stampCreated(T entity, Instant createdAt) {
        entity.setCreatedAt(createdAt);
        return entity;
    }

    private record Users(AppUser admin, AppUser pm, AppUser dev1, AppUser dev2, AppUser viewer) {
        List<AppUser> all() {
            return List.of(admin, pm, dev1, dev2, viewer);
        }
    }

    /** 一次种子过程的上下文，避免方法间传一长串参数。 */
    private static final class Seed {
        LocalDate today;
        Users users;
        Workspace workspace;
        final Map<String, Label> labels = new HashMap<>();
        final Map<String, Project> projects = new LinkedHashMap<>();
        final Map<String, Sprint> sprints = new HashMap<>();
        final Map<String, Milestone> milestones = new HashMap<>();
        final Map<String, List<Task>> tasksByProject = new LinkedHashMap<>();
        final Map<Long, Long> seqByProject = new HashMap<>();
        final Map<String, Integer> rankByColumn = new HashMap<>();
    }
}
