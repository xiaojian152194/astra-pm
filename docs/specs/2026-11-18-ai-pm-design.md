# Astra PM · 设计文档（项目管理系统）

> 日期：2026-11-18 ｜ 状态：已确认（技术栈 C：Vue3 + Spring Boot 3，Java 17）

## 1. 背景与定位

中小研发/交付团队需要一套**可私有化部署、自带大模型、自带知识库**的项目管理系统。现有开源方案（Plane / OpenProject / Taiga / Focalboard / Vikunja）协作主干成熟但 AI 侧近乎空白；商业方案（Linear / Jira / ClickUp / Notion）AI 做得好却只能 SaaS。

Astra PM 的定位：**协作主干对齐 Plane/Linear 的完成度 + AI 与知识库作为一等公民 + 数据与模型全部留在自己机房**。

三个差异化：

1. **换模型只改三行配置**（`base_url` / `model` / `api_key`），支持 DeepSeek / 通义 / 智谱 / Ollama / vLLM；AI 全部走当前用户权限，可整站关闭。
2. **知识库是项目实体的副产物**：知识库绑定到项目，检索结果带 chunk 级引用可直接跳回任务详情；向量化与文档解析交给 [WeKnora](https://github.com/Tencent/WeKnora)，本系统不重复造 RAG。
3. **MCP 预留**：对外暴露项目管理 MCP Server（给 Claude/Cursor/DSH），对内作为 Client 接 Git/CI。

## 2. 范围（一期）

| 模块 | 一期交付 |
| --- | --- |
| 账号与租户 | 注册/登录（JWT）、工作区（多租户隔离）、成员邀请、5 级角色 RBAC |
| 项目 | 项目 CRUD、项目成员、里程碑、迭代（Sprint）、项目概览 |
| 任务 | 任务/子任务、类型、优先级、状态、标签、指派、起止日期、估算、评论 @提及 |
| 视图 | 看板（拖拽跨列 + 列内排序）、列表（筛选/排序/分页）、甘特时间线、仪表盘 |
| 协作 | 活动流、站内通知、Webhook（企微/飞书/钉钉/通用 JSON） |
| 工时 | 工时登记、按人/按任务汇总、燃尽图 |
| AI | 对话助手（SSE 流式 + 工具调用读写项目数据）、任务拆解、周报生成、风险扫描、自然语言查询 |
| 知识库 | WeKnora 适配器：知识库绑定、文档上传/删除/解析状态、语义检索、RAG 问答（引用） |
| 附件 | 本地磁盘 / MinIO 双后端，任务附件上传下载 |
| 平台 | 模型与知识库配置热更新、AI 用量审计、OpenAPI 文档、Docker 部署 |

**明确不做**：关键路径/成本核算（OpenProject 护城河）、低代码引擎、IM 与音视频、自研向量库。

## 3. 架构

```
浏览器 (Vue3 + Vite + Element Plus + Pinia)
   │  HTTPS  /api/**   (JWT in Authorization)
   ▼
Spring Boot 3 (Java 17, context-path=/api)
   ├── web        Controller → Service → Repository (Spring Data JPA)
   ├── security   JwtAuthFilter + MembershipService(工作区级 RBAC)
   ├── ai         LlmClient(OpenAI 兼容) + ToolRegistry + SseEmitter 编排
   ├── kb         WeKnoraClient(HTTP/SSE 代理) + KbBinding
   ├── storage    LocalStorage | MinioStorage (接口 StorageService)
   └── notify     NotificationService + WebhookSender
   │
   ├── H2 file (开发默认, 零依赖) / PostgreSQL (生产, 改 3 个环境变量)
   └── WeKnora (外部服务, /api/v1, X-API-Key)
```

**为什么单体**：一期规模（<50 人团队、<10 万任务）单进程足够；拆分微服务只会放大部署与事务成本。AI/KB 均为**端口-适配器**结构，后续可独立进程化。

### 3.1 目录

```
backend/  com.astra.pm.{common,config,auth,user,workspace,project,task,milestone,worklog,
                          attachment,activity,notification,dashboard,ai,kb,setting,seed}
frontend/ src/{api,stores,router,views,components,layouts,styles,utils}
deploy/   docker-compose.yml, nginx.conf, backend.Dockerfile, frontend.Dockerfile
docs/     specs/, weknora-api-spec.md, competitive-analysis.md, api.md
```

## 4. 数据模型（核心）

所有业务实体 `extends BaseEntity`（`id`, `createdAt`, `updatedAt`），除 `AppUser`/`Workspace` 外均带 `workspaceId` 做租户隔离。

| 实体 | 关键字段 |
| --- | --- |
| AppUser | email(唯一), passwordHash(BCrypt), displayName, title, avatarColor, systemAdmin, enabled |
| Workspace | name, slug(唯一), description, color, ownerId |
| Membership | workspaceId, userId, role(OWNER/ADMIN/PM/MEMBER/VIEWER) |
| Project | workspaceId, name, projectKey, description, status, color, ownerId, startDate, dueDate, progress, taskSeq |
| ProjectMember | projectId, userId, role(LEAD/MEMBER/VIEWER) |
| Milestone | projectId, name, description, dueDate, status |
| Sprint | projectId, name, goal, startDate, endDate, status(PLANNED/ACTIVE/COMPLETED) |
| Task | projectId, parentId, taskKey(如 AST-12), title, description, status, priority, type, assigneeId, reporterId, sprintId, milestoneId, startDate, dueDate, estimateHours, boardRank, completedAt, archived, labels |
| Label | workspaceId, name, color |
| Comment | taskId, authorId, content, edited |
| Worklog | taskId, projectId, userId, hours, workDate, note |
| Attachment | workspaceId, taskId, uploaderId, filename, contentType, size, storageKey, storageType |
| Activity | workspaceId, projectId, taskId, actorId, type, summary, payload(JSON) |
| Notification | workspaceId, userId, type, title, body, link, read |
| AiConversation | workspaceId, projectId, userId, title |
| AiMessage | conversationId, role(user/assistant/tool), content, toolCalls(JSON), citations(JSON) |
| AiUsage | workspaceId, userId, kind, model, promptTokens, completionTokens, latencyMs |
| KbBinding | workspaceId, projectId(可空), kbId, kbName, description, enabled |
| AppSetting | workspaceId(可空=全局), settingKey, settingValue |

**并发**：任务编号用 `Project.taskSeq` 原子自增（`@Modifying update ... set task_seq = task_seq + 1`）；看板排序用 `boardRank` 整数，拖拽时重排该列（列内任务数 < 200，代价可接受）。

## 5. 权限模型

工作区级角色（请求头 `X-Workspace-Id` 决定上下文，服务端按 `Membership` 校验）：

| 角色 | 读 | 建/改任务 | 项目管理 | 成员与设置 |
| --- | --- | --- | --- | --- |
| OWNER | ✅ | ✅ | ✅ | ✅ |
| ADMIN | ✅ | ✅ | ✅ | ✅ |
| PM | ✅ | ✅ | ✅ | ❌ |
| MEMBER | ✅ | ✅ | ❌ | ❌ |
| VIEWER | ✅ | ❌ | ❌ | ❌ |

AI 工具调用**继承当前用户权限**：工具内部一律走同一套 `MembershipService` 校验，不允许模型越权写数据；只读工具（查询/统计）也不跨工作区。

**账号开通是系统级权限，不随工作区角色走**：`POST /auth/register` 已移除（自助注册关闭），账号的创建/停用/密码重置只能由 `systemAdmin` 通过 `/admin/users` 完成；工作区 OWNER/ADMIN 只能把**已存在的账号**拉进工作区并分配角色。内置管理员由启动引导 `astra.bootstrap.*` 保证存在（默认 `admin@inspur.com`），不随种子数据一起被删除。

**跨租户例外只有一个人群**：系统管理员。`/admin/workspaces` 让他看到全部工作区并做增删改；`MembershipService.require()` 在他没有成员记录时返回一个临时的 ADMIN 角色（不落库），所以他能带任意 `X-Workspace-Id` 进入别的工作区看项目。普通成员的隔离不变：只能看到自己 `Membership` 里有的工作区，越权请求一律 403。

## 6. AI 层设计

```
AiController ──► AiChatService ──► LlmClient (OpenAI /chat/completions, stream=true)
                      │                  ▲
                      ├── PromptBuilder  │  tools (function calling)
                      └── ToolRegistry ──┘  12 个只读/写入工具
```

- **配置热更新**：`SettingService` 先读 `AppSetting`，缺省回落到 `application.yml`，保存后立即生效（无需重启）。
- **流式协议**：后端向浏览器发 `text/event-stream`，事件 `delta`（增量文本）、`tool`（工具开始/结束）、`citation`、`usage`、`done`、`error`。
- **工具清单**：`list_projects`、`get_project_summary`、`list_tasks`、`search_tasks`、`get_task`、`create_task`、`update_task`、`assign_task`、`add_comment`、`create_milestone`、`team_workload`、`kb_search`（转发 WeKnora 检索）。
- **内置技能**（非对话式、一次性生成）：任务拆解（需求文本 → 结构化任务树 → 用户确认后批量落库）、周报（按项目/成员/时间窗聚合 → Markdown）、风险扫描（逾期/无进展/负载失衡 → 风险列表）。
- **审计**：每次调用写 `AiUsage`，记录 token 与耗时；失败不阻塞主流程。

## 7. 知识库集成（WeKnora）

按 `docs/weknora-api-spec.md` 的取证结论实现：

- 鉴权 `X-API-Key`（空间级 key 可省略 `X-Tenant-ID`）；Base URL `http://host:8080/api/v1`。
- 响应包为 `{"success":true,"data":...}` / `{"success":false,"error":{code,message}}` —— **不是** code/data/message，客户端需先判 HTTP 状态再看 `success`。
- 上传：`POST /knowledge-bases/{id}/knowledge/file`，multipart 字段 `file`，附带 `fileName`（可带相对路径做目录归类）、`metadata`(JSON 字符串)。
- 检索：`POST /knowledge-search`，条数用 `match_count`（无顶层 `top_k`），分数字段 `score`。
- 问答：`POST /knowledge-chat/{sessionId}`，SSE 帧为 `event: message` + `data: {response_type, answer:{content}}`，**结束标记是 `response_type=complete`**（不依赖 `[DONE]`）。
- 所有 WeKnora 调用由后端代理，API Key 绝不下发浏览器；SSE 透传需关闭缓冲。

失败降级：WeKnora 不可用时，知识库页面提示「未连接」，AI 对话中 `kb_search` 返回空并降级为纯模型回答，不阻断主线功能。

## 8. 视图与交互

- **看板**：按状态分列，跨列拖拽改状态、列内拖拽改 `boardRank`，乐观更新 + 失败回滚。
- **列表**：服务端筛选（项目/状态/负责人/优先级/标签/关键词）+ 分页 + 排序。
- **甘特**：按月刻度，任务条按 startDate/dueDate 定位，拖拽条改期，里程碑为菱形标记。
- **仪表盘**：项目进度、任务状态分布、成员工时、逾期 Top N、燃尽曲线（ECharts）。
- **AI 助手**：右侧抽屉 + 全屏页两种形态；对话可见工具调用过程；生成的任务拆解结果先预览再一键入库。
- **知识库**：左侧知识库列表（WeKnora 同步）、文档上传与解析状态轮询、右侧 RAG 问答带引用卡片（点击跳转原文片段）。

## 9. 错误处理与可观测

- 统一响应 `{code, message, data}`；`GlobalExceptionHandler` 收敛校验/权限/未捕获异常。
- 外部依赖（LLM/WeKnora/MinIO/Webhook）统一超时 + 明确错误码 `50200`，前端给出可操作提示。
- `AiUsage` 表 + Actuator `/actuator/health`；关键链路日志带 `workspaceId/userId`。
- 前端 axios 拦截器：401 → 清 token 跳登录；`code!=0` → ElMessage 提示。

## 10. 部署

- 开发：`mvn spring-boot:run`（H2 文件库）+`npm run dev`（Vite 代理 `/api`）。
- 生产：`docker compose up -d`（backend + frontend/nginx + postgres，可选 weknora + minio）；nginx 反代 `/api` 且对 SSE 关闭 buffering。
- 数据：默认 `./data/astra-pm.mv.db`；切 PG 只需 `DB_URL/DB_USERNAME/DB_PASSWORD/DB_DRIVER`。

## 11. 测试策略

- 后端：`@SpringBootTest` 覆盖鉴权、租户隔离、任务状态机、AI 工具权限；关键 Service 单测。
- 前端：`vue-tsc` 类型检查 + 构建通过；核心交互（看板拖拽、AI 流式）手工回归清单。
- 交付前必须实跑：注册→建项目→建任务→拖看板→记工时→AI 拆解→知识库问答。

## 12. 里程碑

| 阶段 | 内容 |
| --- | --- |
| M1 | 鉴权/工作区/项目/任务/看板/列表（可跑通的主线） |
| M2 | 甘特/仪表盘/里程碑/迭代/工时 |
| M3 | AI 对话 + 工具调用 + 拆解/周报/风险 |
| M4 | WeKnora 知识库全链路 + 附件 + 通知/Webhook |
| M5 | Docker 部署、种子数据、文档、验收 |
