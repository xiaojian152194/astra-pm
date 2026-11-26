# Astra PM · 后端接口契约（v1）

> 所有实现与前端调用必须严格遵守本文件。路径不含 context-path，实际浏览器请求前缀为 `/api`。

## 0. 通用约定

- 响应包：`{"code":0,"message":"ok","data":...}`；错误：`code!=0`，HTTP 状态同步（400/401/403/404/409/502）。
- 鉴权：`Authorization: Bearer <jwt>`；除 `/auth/**`、`/settings/**`、`/kb/health` 外全部需要。
- 租户：业务接口必须带请求头 `X-Workspace-Id: <id>`，服务端用 `membershipService.require(wsId, userId)` 校验。
- 分页：请求 `page`(0 起)、`size`(默认 20)；响应 `PageResponse{items,total,page,size}`。
- 日期：`LocalDate` → `"2026-11-18"`；时间戳 → ISO-8601（`Instant`）。
- 枚举一律大写字符串。
- Controller 只做参数校验与调用 Service；DTO 用 `record`。

## 1. 认证 / 工作区（注册已关闭）

> **不提供自助注册**：`POST /auth/register` 已移除，账号只能由系统管理员通过 `/admin/users` 创建。
> 登录页仅保留登录表单；管理员账号由启动引导（`astra.bootstrap.*`）保证存在。

- `POST /auth/login` `{email,password}` → `AuthRes{token,expiresIn,user,workspaces}`
- `GET /auth/me` → `MeRes{user,workspaces}`
- `PUT /auth/me` `{displayName?,title?,avatarColor?}` → `UserDto`
- `POST /auth/password` `{oldPassword,newPassword}`
- `GET /auth/users?keyword=` → `UserDto[]`（用于项目成员选择，仅能搜到已开通账号）
- `GET /workspaces` → `WorkspaceDto[]`
- `POST /workspaces` `{name,description?}` → `WorkspaceDto`
- `GET /workspaces/{id}` → `{workspace,members[]}`
- `PUT /workspaces/{id}` `{name?,description?,color?}`
- `GET /workspaces/{id}/members` → `MemberDto[]`
- `POST /workspaces/{id}/members` `{email,role}` → `MemberDto`（**只能添加已有账号**，邮箱不存在返回 404）
- `PATCH /workspaces/{id}/members/{userId}` `{role}` → `MemberDto`
- `DELETE /workspaces/{id}/members/{userId}`

## 1.1 用户管理（仅系统管理员）

> 判定：`AppUser.systemAdmin == true`，否则一律 403「只有系统管理员可以管理用户」。
> 与工作区角色无关——工作区 ADMIN 只能把**已有账号**拉进工作区，不能开账号。

- `GET /admin/users?keyword=&page=&size=` → `PageResponse<AdminUserDto>`
- `POST /admin/users` `{email,displayName,password?,title?,systemAdmin?,workspaceId?,role?}` → `{user,initialPassword}`
  - `password` 留空则生成 12 位随机密码，**只在响应里返回一次**
  - `workspaceId` 非空时顺带加入该工作区（`role` 默认 MEMBER）
- `PUT /admin/users/{id}` `{displayName?,title?,enabled?,systemAdmin?}` → `AdminUserDto`
  - 不允许停用自己、不允许取消自己的管理员权限
- `POST /admin/users/{id}/reset-password` `{password?}` → `{password}`（留空自动生成）
- `DELETE /admin/users/{id}` → `void`
  - 不可删除自己；系统至少保留一个管理员（否则 400）
  - 级联清理：工作区成员关系、项目成员、站内通知、该用户工时、AI 会话与消息
  - 指派给他的任务 `assigneeId` 置空（变「未指派」）；评论与活动流保留作历史，作者显示为空

`AdminUserDto{id,email,displayName,title,avatarColor,systemAdmin,enabled,workspaceCount,lastLoginAt,createdAt}`

## 1.2 工作区管理（仅系统管理员）

> 跨租户视角：管理员可以看到并维护**所有**工作区；普通用户只能看到自己加入的工作区。
> 管理员没有成员记录时，`MembershipService` 返回一个临时的 ADMIN 角色（不落库），
> 因此管理员可以直接带 `X-Workspace-Id: 任意工作区` 访问其项目/任务。

- `GET /admin/workspaces` → `AdminWorkspaceDto[]`（按创建时间倒序）
- `POST /admin/workspaces` `{name,description?,color?,ownerId?}` → `AdminWorkspaceDto`
  - `ownerId` 留空则归当前管理员；创建时自动给所有者建 OWNER 成员关系
- `PUT /admin/workspaces/{id}` `{name?,description?,color?,ownerId?,archived?}` → `AdminWorkspaceDto`
  - 传 `ownerId` 会转移所有者：新所有者升为 OWNER，原所有者降为 ADMIN
  - `archived=true` 即归档（归档后不再出现在 `/workspaces` 列表里，数据保留）
- `DELETE /admin/workspaces/{id}` → `void`（**硬删除，不可恢复**）
  - 级联清理：项目、任务（含 task_label 关联）、评论、工时、附件（含本地/对象存储文件）、
    里程碑、迭代、标签、活动、通知、知识库绑定、AI 会话与消息、用量记录、成员关系
  - 账号本身不删除

`AdminWorkspaceDto{id,name,slug,description,color,ownerId,ownerName,memberCount,projectCount,taskCount,archived,createdAt}`

`UserDto{id,email,displayName,avatarColor,title,systemAdmin}`
`WorkspaceDto{id,name,slug,description,color,role,ownerId,memberCount,createdAt}`
`MemberDto{userId,email,displayName,avatarColor,title,role,joinedAt}`

## 2. 项目

- `GET /projects?keyword=&status=&page=&size=` → `PageResponse<ProjectDto>`
- `POST /projects` `{name, projectKey?, description?, color?, startDate?, dueDate?, memberIds?[]}` → `ProjectDto`
- `GET /projects/{id}` → `ProjectDetail{project, members[], stats}`
- `PUT /projects/{id}` `{name?,description?,status?,color?,startDate?,dueDate?}` → `ProjectDto`
- `DELETE /projects/{id}`（软删除：archived=true）
- `GET /projects/{id}/members` → `ProjectMemberDto[]`
- `POST /projects/{id}/members` `{userId, role}` → `ProjectMemberDto`
- `DELETE /projects/{id}/members/{userId}`

```
ProjectDto{id,workspaceId,name,projectKey,description,status,color,ownerId,ownerName,
           startDate,dueDate,taskCount,doneCount,progress,memberCount,createdAt}
ProjectMemberDto{userId,displayName,email,avatarColor,role,taskCount}
ProjectStats{total,done,inProgress,overdue,todo,progress,myOpen}
```
`projectKey` 缺省由名称首字母生成（大写、2-6 位、工作区内唯一）；`progress` = done/total*100 取整。

## 3. 任务

- `GET /projects/{id}/tasks?status=&assigneeId=&priority=&type=&keyword=&page=&size=` → `PageResponse<TaskDto>`
- `GET /projects/{id}/board` → `{columns:[{status,count,tasks:[TaskDto]}]}`（列顺序 TODO/IN_PROGRESS/REVIEW/DONE，CANCELLED 不入看板）
- `GET /projects/{id}/gantt` → `{tasks:[{id,taskKey,title,status,assigneeName,startDate,dueDate,progress}], milestones:[{id,name,dueDate,status}]}`
- `GET /tasks?projectId=&mine=&status=&page=&size=`（跨项目列表，`mine=true` 限定当前用户）
- `POST /projects/{id}/tasks` `{title, description?, status?, priority?, type?, assigneeId?, parentId?, sprintId?, milestoneId?, startDate?, dueDate?, estimateHours?, labelIds?[]}` → `TaskDto`
- `GET /tasks/{id}` → `TaskDetail{task, children[], comments[], attachments[], worklogs[], activities[]}`
- `PUT /tasks/{id}` 同 POST 字段（全可选）+ `{boardRank?}` → `TaskDto`
- `PATCH /tasks/{id}/status` `{status, boardRank?}` → `TaskDto`
- `PATCH /tasks/{id}/move` `{status, boardRank}` → `TaskDto`（看板拖拽；同列内重排）
- `DELETE /tasks/{id}`（软删除）
- `GET /tasks/{id}/comments` → `CommentDto[]`
- `POST /tasks/{id}/comments` `{content}` → `CommentDto`

```
TaskDto{id,taskKey,projectId,projectName,parentId,title,description,status,priority,type,
        assigneeId,assigneeName,assigneeColor,reporterId,reporterName,
        sprintId,milestoneId,startDate,dueDate,estimateHours,spentHours,boardRank,
        labels:[{id,name,color}],childCount,commentCount,createdAt,updatedAt,completedAt}
CommentDto{id,taskId,authorId,authorName,authorColor,content,edited,createdAt}
```

规则：`status=DONE` 时写 `completedAt`；从 DONE 改为其它状态清空。`taskKey = projectKey + "-" + seq`（`Project.taskSeq` 原子自增）。`boardRank` 新建放列尾。

## 4. 标签 / 里程碑 / 迭代

- `GET /labels` → `LabelDto{id,name,color}[]`；`POST /labels{name,color}`；`DELETE /labels/{id}`
- `GET /projects/{id}/milestones` → `MilestoneDto{id,name,description,dueDate,status,taskCount,doneCount}[]`
- `POST /projects/{id}/milestones` `{name,description?,dueDate?,status?}`；`PUT /milestones/{id}`；`DELETE /milestones/{id}`
- `GET /projects/{id}/sprints` → `SprintDto{id,name,goal,startDate,endDate,status,taskCount,doneCount}[]`
- `POST /projects/{id}/sprints` `{name,goal?,startDate?,endDate?}`；`PUT /sprints/{id}`
- `POST /sprints/{id}/start`（同项目其它 ACTIVE 置 COMPLETED）；`POST /sprints/{id}/complete`

## 5. 工时 / 仪表盘

- `GET /projects/{id}/worklogs?from=&to=&userId=` → `WorklogDto{id,taskId,taskKey,taskTitle,userId,userName,userColor,hours,workDate,note}[]`
- `POST /worklogs` `{taskId,hours,workDate,note?}` → `WorklogDto`
- `DELETE /worklogs/{id}`
- `GET /projects/{id}/workload?from=&to=` → `[{userId,userName,userColor,hours,estimateHours}]`
- `GET /projects/{id}/burndown?from=&to=` → `{totalEstimate,totalSpent,points:[{date,remaining,ideal}]}`
- `GET /dashboard/overview` (header 租户) → 
```
{projectCount,activeProjectCount,taskCount,openTaskCount,doneTaskCount,overdueCount,dueSoonCount,
 myOpenTaskCount,memberCount,
 statusDistribution:[{status,count}], priorityDistribution:[{priority,count}],
 workload:[{userId,userName,userColor,hours}],
 projects:[{id,name,projectKey,color,progress,taskCount,doneCount,overdueCount}],
 upcoming:[{id,taskKey,title,projectId,projectName,dueDate,status}]}
```

## 6. AI

- `GET /ai/config` → `{enabled,configured,model,baseUrl}`（不返回 key）
- `GET /ai/models` → `{ok,models:[string],message}`（走 OpenAI 兼容 `/v1/models`，Ollama 云与本地同样支持；失败时 `ok=false` 并在 message 里说明原因）
- `GET /ai/conversations` → `{id,title,projectId,updatedAt}[]`
- `POST /ai/conversations` `{title?,projectId?}` → `{id,title,projectId,updatedAt}`
- `DELETE /ai/conversations/{id}`
- `GET /ai/conversations/{id}/messages` → `{id,role,content,toolCalls,citations,createdAt}[]`
- `POST /ai/chat`（SSE，`text/event-stream`）`{conversationId?, projectId?, message, kbIds?[]}`
  事件：`delta{text}` / `tool{name,status:running|done,args,result}` / `citation{...}` / `usage{promptTokens,completionTokens}` / `done{conversationId,messageId}` / `error{message}`
- `POST /ai/breakdown` `{projectId, requirement, maxTasks?}` → `{tasks:[{title,description,priority,estimateHours,subtasks:[{title,estimateHours}]}]}`（不入库）
- `POST /ai/breakdown/apply` `{projectId, tasks[]}` → `{created:number}`（批量建任务，父任务+子任务）
- `POST /ai/weekly-report` `{projectId?, from, to}` → `{markdown}`
- `POST /ai/risk-scan` `{projectId?}` → `{risks:[{level:HIGH|MEDIUM|LOW,title,detail,taskId?,suggestion}]}`
- `GET /ai/usage` → `{calls,promptTokens,completionTokens,days}`

**工具（function calling）**：`list_projects`、`get_project_summary`、`list_tasks`、`search_tasks`、`get_task`、`create_task`、`update_task`、`assign_task`、`add_comment`、`team_workload`、`kb_search`。全部经 `MembershipService` 校验。

## 7. 知识库（WeKnora 适配）

- `GET /kb/health` → `{connected,message,baseUrl}`
- `GET /kb/knowledge-bases` → `{id,name,description,documentCount,updatedAt}[]`（实时查 WeKnora；失败返回 502 并带 message）
- `POST /kb/knowledge-bases` `{name,description?}` → 同上
- `GET /kb/bindings` → `KbBindingDto{id,kbId,kbName,projectId,description,enabled}[]`
- `POST /kb/bindings` `{kbId,kbName,projectId?,description?}` → `KbBindingDto`
- `DELETE /kb/bindings/{id}`
- `GET /kb/knowledge-bases/{kbId}/documents` → `{id,title,fileName,parseStatus,size,createdAt,errorMessage}[]`
- `POST /kb/knowledge-bases/{kbId}/documents` multipart `file`（可加 query `projectId`） → 文档对象
- `DELETE /kb/knowledge-bases/{kbId}/documents/{docId}`
- `POST /kb/search` `{kbIds:[],query,matchCount?}` → `{results:[{content,score,documentId,documentTitle,chunkId}]}`
- `POST /kb/chat`（SSE）`{kbIds:[],query,sessionId?}` → `delta{text}` / `citation{...}` / `done{sessionId}` / `error{message}`

实现要点见 `docs/weknora-api-spec.md`：`X-API-Key`、`{"success":true,"data":...}`、`match_count`、SSE 结束标记 `response_type=complete`。

## 8. 附件 / 设置

- `POST /attachments` multipart `file` + `taskId?`/`projectId?` → `AttachmentDto{id,filename,contentType,size,url,createdAt}`
- `GET /attachments/{id}/download` → 二进制（`Content-Disposition`）
- `GET /tasks/{id}/attachments` → `AttachmentDto[]`
- `DELETE /attachments/{id}`
- `GET /settings` → `{llm:{baseUrl,model,temperature,apiKeyMasked,configured}, weknora:{baseUrl,apiKeyMasked,apiKeyHeader,configured}, webhook:{url,enabled}, features:{aiEnabled,kbEnabled}}`
- `PUT /settings/llm` `{baseUrl,apiKey?,model,temperature?}`；`PUT /settings/weknora` `{baseUrl,apiKey?,apiKeyHeader?}`；`PUT /settings/webhook` `{url?,enabled,secret?}`
- `POST /settings/llm/test` → `{ok,message,latencyMs,model}`
- `POST /settings/weknora/test` → `{ok,message,latencyMs}`
- 设置接口仅 `systemAdmin` 或工作区 OWNER/ADMIN 可写；读对登录用户开放。

## 9. 活动 / 通知（已实现）

- `GET /activities?projectId=&page=&size=` → `PageResponse<{id,type,summary,actorId,projectId,taskId,payload,createdAt}>`
- `GET /notifications?page=&size=`；`GET /notifications/unread-count`；`POST /notifications/read-all`；`POST /notifications/{id}/read`
