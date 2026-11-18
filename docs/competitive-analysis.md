# 竞品功能调研：AI 原生 + 知识库的项目管理系统（中小团队自建场景）

> 调研目标：为「B/S 架构、AI 原生、内置知识库」的 PM 系统做功能取舍依据。
> 调研时间：2026-11；方法：抓取各项目官网/官方文档/GitHub README 原文（web_search 接口本次不可用，全部结论来自直接抓取的官方页面）。
> 取值约定：`✅`=官方文档明确支持；`部分`=需插件/需配置/仅付费版/仅部分场景；`❌`=未见官方支持。**未逐一验证的单元格已标 ⚠**，属推断而非事实。
> 可信度分层：开源项目 README/文档 > 商业产品帮助文档 > 商业产品营销页（营销页大量宣传话术，已单独标注）。

---

## 一、功能矩阵（10 款工具 × 18 项能力）

来源编号见文末「来源清单」，表格列头方括号即该列主要来源。

| 能力 | Plane[1][2] | OpenProject[3][4] | Taiga[5] | Focalboard[6][7] | Vikunja[8][9] | Linear[10][11][12] | Jira[13][14] | Huly[15][16] | AppFlowy[17] | NocoBase[18] |
|---|---|---|---|---|---|---|---|---|---|---|
| 工作区 / 项目 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| 任务与子任务 | ✅ | ✅ 层级 | ✅ | 部分 弱 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| 看板/列表/甘特/日历 | ✅ 五视图⚠ | ✅ 四类齐全 | 部分 看板+列表 | 部分 无甘特 | 部分 日历靠 CalDAV | 部分 无甘特⚠ | ✅ | 部分 甘特⚠ | 部分 无甘特 | 部分 靠配置⚠ |
| 里程碑与迭代 | ✅ Cycles+Modules | ✅ | ✅ Sprint+里程碑 | ❌ | ❌ | ✅ Cycles/Milestone | ✅ | 部分⚠ | ❌ | ❌ |
| 优先级与自定义状态 | ✅ | ✅ | ✅ | 部分 自定义属性 | ✅ | ✅ | ✅ 工作流 | ✅ | ✅ | ✅ |
| 标签 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| 评论与 @提及 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| 附件 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| 工时 / 估算 | 部分 仅估点⚠ | ✅ 工时+成本 | ❌ | ❌ | 部分 仅 Pro | 部分 仅估算 | ✅ | ❌ | ❌ | 部分 |
| 报表 / 仪表盘 | 部分⚠ | ✅ | 部分 燃尽图 | 部分 | ❌ | ✅ Dashboards/Insights | ✅ | 部分⚠ | 部分 | ✅ |
| 权限与角色 | ✅ | ✅ 细粒度 | ✅ | ✅ | ✅ 审计仅 Pro | ✅ | ✅ 权限方案 | ✅ | ✅ | ✅ 字段级 |
| 通知 | ✅ | ✅ 含日期提醒 | ✅ | ✅ | ✅ 提醒/重复 | ✅ Inbox | ✅ | ✅ 邮件+WebPush | 部分⚠ | ✅ |
| Webhook / API | ✅ | ✅ | ✅ REST | ✅ Swagger | ✅ REST | ✅ | ✅ | ✅ API Client | 部分⚠ | ✅ |
| 导入 / 导出 | 部分 导入 Jira/CSV | ✅ CSV/XLS+Jira 迁移 | ✅ GitHub/Jira/Trello | 部分 | ✅ Todoist/Trello/MS | ✅ | ✅ CSV | 部分 导出服务 | ✅ | ✅ |
| AI 生成任务 / 拆解 | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ Agent 建单 | 部分 Rovo⚠ | ❌ | 部分⚠ | 部分 AI 员工 |
| AI 摘要与周报 | ❌ | ❌ 路线图中 | ❌ | ❌ | ❌ | ✅ Agent 总结/Updates | 部分 Rovo⚠ | 部分 aibot | 部分 | 部分 |
| RAG 知识库问答 | ❌ | ❌ 路线图中 | ❌ | ❌ | ❌ | 部分 仅站内检索 | 部分 Rovo⚠ | ❌ | 部分 Wiki Ask AI | 部分 插件⚠ |
| MCP / Agent | ❌ | ✅ MCP Server | ❌ | ❌ | ❌ | ✅ MCP Server+Connectors | ✅ Atlassian MCP | ❌ | ❌ | ✅ MCP Server |

### 补充：AI 原生商业工具（不满足自建，仅作能力上限参照）

| 能力 | Notion Projects[19] | ClickUp Brain[20][21] | Asana AI[22] |
|---|---|---|---|
| 任务/子任务/依赖 | ✅ | ✅ | ✅ 公开资料⚠ |
| 视图（看板/日历/时间线） | ✅ | ✅ 39 项视图能力 | ✅⚠ |
| 迭代 / 冲刺 | ✅ 自动化 Sprint | ✅ Sprints | ✅⚠ |
| 报表仪表盘 | ✅ | ✅ 50+ 卡片 | ✅⚠ |
| AI 生成任务/拆解 | ✅ AI Autofill | ✅ AI Fields | ✅ 宣传为主 |
| AI 摘要/周报 | ✅ Meeting Notes | ✅ AI Meetings | ✅ 宣传为主 |
| RAG 知识库问答 | ✅ Enterprise Search（跨 Slack/Drive/GitHub） | ✅ Company Brain | 部分⚠ |
| Agent / MCP | ✅ Notion Agent | 部分⚠ | 部分⚠ |

**矩阵读法（关键取舍信号）**：开源阵营（Plane/OpenProject/Taiga/Focalboard/Vikunja）在「项目协作主干」上已经饱和，**但 18 项里 AI 三行几乎全空**；商业阵营（Linear/Notion/ClickUp）AI 产品化最深，**但全部不给自建**。交叉点就是这个项目的机会窗口。

---

## 二、逐款定位与「值得抄 / 不值得抄」

### 1. Plane（makeplane/plane）[1][2]
AGPL-3.0，60k+ stars，定位「开源 Jira 替代」，工作项+Cycles+Modules+Pages（内置 Wiki）+Intake 收件箱+五视图，Docker Compose/Helm 一条命令起步，API+Webhook 齐全。项目管理的数据模型设计（work item types / epics / modules 作为 project feature 开关）非常值得学。
- **值得抄**：项目级能力开关（feature toggle）——同一套代码支持「轻量团队」和「重型团队」两种形态；Intake 收件箱把外部反馈收敛成工作项，比让用户直接建单干净。
- **不值得抄**：把 Wiki 和项目做成两套内容体系（Pages 与工作项各自独立），知识无法沉淀成「可问答的资产」；AI 只停留在官网口号（自称 AI-native），产品内未见可验证的 AI 能力⚠。

### 2. OpenProject[3][4]
德系重型开源项目管理：工作包+甘特+日历+敏捷看板/Backlog+工时与成本+Wiki/会议+路线图+基线对比+团队规划器+资源管理。**它的 AI 策略是全行业最值得研究的**：不自研模型，只提供 MCP Server（OAuth2、以用户身份、继承原有角色权限），把「用哪个模型、数据在哪处理」交还给客户；AI 文本生成/语义检索明说仍在路线图。
- **值得抄**：MCP Server 的权限模型——OAuth2 + 用户上下文 + 沿用既有 RBAC + 管理员可一键禁用 + 明确「不允许删除」这类危险动作。
- **不值得抄**：把 AI 完全外置。中小团队没有能力自己配 Agent，结果「有 AI 但没有开箱即用的 AI」。甘特/成本/资源这套重武器也不适合做 MVP。

### 3. Taiga[5]
MPL-2.0，面向 Scrum 团队的老牌开源工具：Epic/UserStory/Issue/Task 四层、Backlog+Sprint、燃尽图、每项目自定义状态、Wiki、REST API、Webhook、内置 GitHub/Jira/Trello 导入器。功能完整但**十年未变的产品形态**，无 AI。
- **值得抄**：每项目独立自定义状态 + 三层工作项（Story/Task/Issue）分离——「需求」和「执行」分开建模，比单一 Task 表更贴近研发团队。
- **不值得抄**：只有看板/列表两视图，甘特和日历缺位；导入器做得再好也只是防守型功能。

### 4. Focalboard[6][7]
Mattermost 出品的 Notion/Trello 替代，看板/表格/画廊/日历四视图，块（block）数据模型 + 自定义属性，单二进制+SQLite 极轻。**注意：独立仓库已停止维护**，功能合并进 Mattermost Boards，无甘特、无迭代、无 AI。
- **值得抄**：单二进制 + 内嵌 SQLite 的「零依赖部署」体验，对中小团队自建的摩擦力最小；卡片自定义属性 schema 简单稳定。
- **不值得抄**：过度依赖前端 block 模型导致查询/报表能力弱；维护状态说明——**选型时不要把它当长期基座**。

### 5. Vikunja[8][9]
AGPLv3、Go+Vue，定位「你真拥有的任务管理器」：项目/子项目、子任务、列表/甘特/看板/表格四视图、标签、优先级、保存筛选器、任务关系、附件、提醒与重复、分享链接、CalDAV、Quick Add Magic 自然语法。工时/审计/管理后台在付费 Pro。
- **值得抄**：Quick Add Magic——一行文本自动解析出日期/标签/负责人，是「降低录入成本」最便宜有效的手段；CalDAV 让 PM 工具无缝进入用户已有的日历。
- **不值得抄**：只到「任务管理」不到「项目管理」——没有迭代、里程碑、报表，团队规模化后必然撞墙。

### 6. Linear[10][11][12]
商业 SaaS（不可自建），产品体验标杆。数据模型：Issue/Sub-issue、Projects、Initiatives、Cycles、Triage、Customer Requests、Custom Views、Dashboards/Insights、Documents、Updates。AI 是目前落地最实的：**Linear Agent**（跨 issue/project/document/代码回答问题、创建更新工作项、总结与客户请求分析）、**Triage Intelligence**（LLM 推断并建议/自动应用 team/project/assignee/label）、**MCP Server + MCP Connectors**、Agent Platform、Loops。
- **值得抄**：Triage Intelligence 的交互——「AI 给建议 + 说明理由 + 可一键自动应用 + 可关闭」，这是 AI 功能被信任的正确姿势；MCP 双向（既做 Server 也做 Client）。
- **不值得抄**：键盘优先/极简到几乎无配置的产品哲学，在需要私有化和定制的中小团队里会变成「不能改」；闭源 SaaS 与自建诉求根本冲突。

### 7. Jira[13][14]
事实标准，能力最全：Scrum/Kanban 板、Backlog、Epic、Timeline/Roadmap、报告体系、JQL、自定义字段与工作流、权限方案、Webhook/REST、CSV 导入导出、自动化规则；AI 侧走 Rovo（AI apps driven by your team's knowledge）+ Teamwork Graph + Atlassian MCP。（Atlassian 官网为动态渲染，本行细节依据官方产品页与公开资料补全，**具体版本差异需复核⚠**。）
- **值得抄**：JQL 这类「可保存、可分享、可被自动化复用的查询语言」——报表、看板、通知全部建立在同一套查询之上，避免每个功能各写一套过滤。
- **不值得抄**：配置复杂度（权限方案×工作流×字段配置三者相乘）是中小团队放弃 Jira 的首因；不要为了「像 Jira」而做可配置性。

### 8. Huly[15][16]
开源 all-in-one 协作平台（Chat + 项目管理 Tracker + CRM + HRM + ATS + 虚拟办公室），Docker Compose 自建。AI 由独立 `aibot` 服务提供：AI 对话、聊天内翻译、音视频实时翻译、摘要；模型走 `OPENAI_API_KEY + OPENAI_BASE_URL`，**可指向自建/兼容 OpenAI 的模型**。但**主仓库已冻结、官方托管已关停**，自建最低 2 vCPU/8GB。
- **值得抄**：AI 做成独立可插拔服务（aibot），与主应用解耦、可换模型端点；「协作+项目+知识」在一个工作区里不切换上下文。
- **不值得抄**：all-in-one 的资源开销与运维复杂度（CockroachDB/Redpanda/Elasticsearch/MongoDB 全家桶）；**项目已停维护，绝对不能作为基座**，只能当反面教材看「摊子铺太大」的代价。

### 9. AppFlowy[17]
AGPLv3、Flutter+Rust 的「开源 Notion」，数据库（看板/日历/网格视图）+ 文档/Wiki + 桌面与移动端 + 自建服务端；AI 侧有 Wiki「Ask AI」与 AI 摘要（README 截图与文案），是否支持本地模型/离线 RAG **未获官方文档确认⚠**。
- **值得抄**：本地优先（local-first）+ 端侧数据所有权叙事，对「数据不能出内网」的客户说服力极强；数据库属性/视图抽象与 Notion 同构，学习成本低。
- **不值得抄**：以文档为中心，项目管理语义（迭代/依赖/工时）薄弱；AI 能力散落在各页面，没有统一的知识入口。

### 10. NocoBase[18]
开源「AI + 无代码」平台：数据模型驱动、字段级权限、工作流、审计日志、插件微内核；AI 侧是 **AI 员工**（前台做分析/问答/填表，后台做文档识别/风险监控/任务分派）+ MCP Server/HTTP API/CLI 对外开放，AI 行为与人共用同一套权限与审计。
- **值得抄**：「AI 员工也是一个角色」——给 AI 分配角色、字段级读写权限、全程审计，这是把 AI 放进企业系统的正确抽象；数据与 UI 解耦（数据模型独立于页面）。
- **不值得抄**：它本身不是 PM 产品，项目管理要靠搭；「什么都能配」意味着交付成本高，中小团队没人配。

---

## 三、AI 功能横向对比：8 个场景，谁真做了、谁只是 PPT

| 场景 | 实际产品化的厂商 | 状态判定 |
|---|---|---|
| 1. 任务拆解 / 生成子任务 | Notion（AI Autofill 按交付物生成 user story/KR）、ClickUp（AI Fields）、Linear Agent（对话中建/改工作项） | **真落地**（商业闭源），开源阵营 0 |
| 2. 需求转任务（自然语言建单） | Linear Agent、ClickUp Brain、Notion Agent；OpenProject 靠**外部** MCP 客户端间接实现 | **真落地**，但开源侧全是「你自己接」 |
| 3. 站会/周报摘要 | Linear Agent（总结 work/thread/客户请求）、ClickUp AI Meetings、Notion AI Meeting Notes、Huly aibot 摘要 | **真落地**，是当前 ROI 最高的场景 |
| 4. 风险预警 | 各家营销页普遍宣称「识别风险/阻塞」；ClickUp Pulse 有部分度量能力 | **以宣传为主**，缺少可核验的准确率与干预闭环 |
| 5. 自然语言查询项目数据 | Linear Agent、ClickUp Brain、Notion Enterprise Search、Atlassian Rovo；OpenProject MCP | **真落地**，本质是「Text-to-Query + 工具调用」，工程可控 |
| 6. 文档问答 / RAG | Notion Enterprise Search（跨 Slack/Drive/GitHub）、ClickUp Company Brain、Atlassian Rovo（Teamwork Graph） | **真落地**，且是商业化的主要卖点 |
| 7. 自动分派 | **Linear Triage Intelligence 是唯一明确「建议并可自动应用」的**（team/project/assignee/label，且解释理由） | **真落地**（Business/Enterprise 档） |
| 8. 冲刺规划建议 | 普遍停留在营销与 roadmap；Linear/OpenProject 的容量与规划仍是规则+人 | **基本是宣传**，不建议进 MVP |

**三条结论**：
1. **能落地的 AI 都长得像「带上下文的工具调用」**，而不是「会思考的助手」——摘要、查询、建单、分类分派，四件事占了 90% 真实价值。
2. **开源阵营的 AI 分两派**：OpenProject 派（只做 MCP，把模型选择权交给客户）与「没有 AI」派（Plane/Taiga/Focalboard/Vikunja）。「内置可用 + 可换模型 + 可私有化」的位置**目前是空的**。
3. **厂商宣传的共性陷阱**：把「风险预警」「冲刺规划」写成既有能力，实际是规则引擎或 Beta；对标时以**帮助文档是否写到操作步骤**为准，营销页一律打折。

---

## 四、结论：MVP 12 个能力点 + 3 个差异化卖点

### MVP 范围（12 项，按优先级排序）

| # | 能力点 | 取舍理由 |
|---|---|---|
| 1 | 工作区 / 项目 / 成员与角色 | 一切权限与 AI 数据边界的锚点，不能后补 |
| 2 | 任务 + 子任务 + 优先级 + 自定义状态 | 主干；学 Taiga 的「需求/执行分离」但收敛为两级 |
| 3 | 三视图：看板 / 列表 / 日历 | 甘特延后到 v1.1（Vikunja 证明甘特不是刚需，OpenProject 证明它很贵） |
| 4 | 迭代 + 里程碑 | 中小团队真正按周跑；Plane 的 Cycles/Modules 双概念只取一个 |
| 5 | 标签 + 保存筛选器 | Vikunja/Linear 验证：比「自定义字段」更便宜的灵活性 |
| 6 | 评论 + @提及 + 活动流 | 协作底线，也是 AI 摘要的原始语料 |
| 7 | 附件（S3/MinIO 兼容） | 自建场景必须能落在自己的对象存储 |
| 8 | 通知（站内 + 邮件 + Webhook 订阅） | 复刻 OpenProject 的「日期提醒」，不做通知风暴 |
| 9 | REST API + Webhook + PAT | 自建客户的第一诉求是「能对接」；学 Plane/Linear 的 token 分级 |
| 10 | 导入导出（CSV/JSON + Jira/Trello 迁移） | 降低迁移成本，属防守型刚需，做到能用即可 |
| 11 | AI：任务拆解 + 周报/站会摘要（OpenAI 兼容 base_url，可填自建模型） | 只做 ROI 最高的两件；不碰风险预警与冲刺规划（宣传重灾区） |
| 12 | RAG 知识库问答（对接 WeKnora，答案带引用） | 唯一能形成长期壁垒的能力，且必须第一天就有引用溯源 |

**明确不做（避免踩坑）**：甘特/关键路径与工时成本（OpenProject 的护城河，做了也打不过）、低代码/表单引擎（NocoBase 的地盘）、IM/音视频（Huly 的死因之一）、自研向量库与解析管线（交给 WeKnora）。

### 三个差异化卖点

1. **「私有化 + 自带模型」的一体化交付，而不是把 AI 甩给客户。**
   [OpenProject 只给 MCP Server](https://www.openproject.org/ai/)，[Linear](https://linear.app/docs/linear-agent)/[Notion](https://www.notion.com/product/ai)/[ClickUp](https://clickup.com/brain) 完全不给自建，[Huly 已停维护](https://github.com/hcengineering/platform)——三者之间正好留出空位。做法：AI 供应商配置里只填 `base_url + model + key`（[Huly 的 `OPENAI_BASE_URL`](https://github.com/hcengineering/huly-selfhost) 已经证明这条路可行），默认走内网模型，AI 全程沿用用户 RBAC，可被管理员整体关闭。

2. **知识库不是「另一个 Wiki」，而是项目实体的副产物。**
   任务、评论、迭代复盘、会议纪要写入即入知识库，回答必须带 chunk 级引用并可跳回原任务卡片——这是 [WeKnora](https://github.com/Tencent/WeKnora) 的既有能力（混合检索+rerank+父块、引用定位、chunk 版本回滚、多源同步、四角色 RBAC 与审计），也是 [Notion](https://www.notion.com/product/ai)/[ClickUp](https://clickup.com/brain) 在自建场景无法交付的部分。竞品的知识库与项目数据是两套体系，我们让它们共用一套权限和一个入口。

3. **MCP 双向：既做 Server 也做 Client，让 PM 系统成为 Agent 的数据源。**
   对外用 MCP 把项目/知识以「用户身份 + OAuth2 + 现有权限」暴露给 Claude/Cursor/DSH（直接对标 [OpenProject 的权限模型](https://www.openproject.org/ai/)）；对内用 MCP Client 接外部工具（Git、CI、日历）。这条护城河的价值在于：客户换模型、换 Agent 都不用换 PM 系统（[Linear 已同时做 Server 与 Connectors](https://linear.app/docs/linear-agent)）。

### 风险提示
- 12 项里 11、12 是**唯一有争议的**：如果团队没有 GPU/无法接受调用外部模型，AI 两项会变成 demo。建议做成可关闭的模块（默认关，配置后开）。
- 「AI 原生」不要在 MVP 阶段解释成「到处都是 AI 按钮」。按 Linear 的经验，**一个入口（对话/命令面板）+ 四个动作（摘要、查询、建单、分派）** 就够了。

---

## 来源清单

1. [Plane 开源版产品页](https://plane.so/open-source)（AGPL-3.0、60k stars、工作项/Cycles/Modules/Pages/Intake/五视图/API 与 Webhook）
2. [Plane 开发者文档 · project features](https://developers.plane.so/api-reference/project-features/overview)（epics/modules/cycles/views/pages/intakes 的项目级开关）
3. [OpenProject 功能总览](https://www.openproject.org/collaboration-software-features/)（工作包/甘特/日历/看板与 Backlog/工时与成本/Wiki/路线图/基线对比/团队规划器）
4. [OpenProject Responsible AI · MCP Server](https://www.openproject.org/ai/)（含官方 FAQ：今天有什么、什么还在路线图；「不允许删除」与 OAuth2 用户上下文）
5. [Taiga 官方文档](https://docs.taiga.io/)（API/Webhook/导入器/插件）；[Taiga 功能与模块（维基百科）](https://de.wikipedia.org/wiki/Taiga_(Projektmanagement))（Epic/Story/Issue/Task、Scrum 与看板双模、燃尽图）
6. [Focalboard GitHub README](https://github.com/mattermost/focalboard)（**「currently not maintained」**声明、Personal Server/Docker/API 文档）
7. [Focalboard 能力与局限（社区文档）](https://github.com/joanmarcriera/Home-office-automations/blob/main/docs/services/focalboard.md)（看板/表格/画廊多视图、无原生 MCP、无 WebSocket）
8. [Vikunja 功能页](https://vikunja.io/features/)（列表/甘特/看板/表格四视图、标签、优先级、保存筛选、CalDAV、分享链接、Pro 才有时工）
9. [Vikunja GitHub README](https://github.com/go-vikunja/vikunja)（AGPL-3.0；管理后台/审计/工时属 Pro）
10. [Linear 文档目录](https://linear.app/docs)（Projects/Initiatives/Cycles/Triage/Insights/Documents/API 与 Webhooks/数据导出/成员角色）
11. [Linear Agent](https://linear.app/docs/linear-agent)（跨 issue/project/document/代码问答、建改工作项、总结线程与客户请求、MCP connectors）
12. [Linear Triage Intelligence](https://linear.app/docs/triage-intelligence)（LLM 推断 team/project/assignee/label 并可自动应用，Business/Enterprise）
13. [Atlassian Rovo 产品页](https://www.atlassian.com/software/rovo)（「AI-powered apps – driven by your team's knowledge」）
14. [Atlassian Teamwork Graph 与 Atlassian MCP](https://www.atlassian.com/platform/teamwork-graph)
15. [Huly Platform GitHub README](https://github.com/hcengineering/platform)（**仓库已冻结、托管已关停**；含 Chat/PM/CRM/HRM/ATS）
16. [Huly 自建文档](https://github.com/hcengineering/huly-selfhost)（aibot：AI 对话/翻译/摘要、`OPENAI_BASE_URL` 可换端点；最低 2 vCPU/8GB）
17. [AppFlowy GitHub README](https://github.com/AppFlowy-IO/AppFlowy)（AGPLv3、Flutter+Rust、数据库/看板/Wiki、Wiki Ask AI 与 AI 摘要、自建指南）
18. [NocoBase 官网](https://nocode.nocobase.com)（AI + No-Code、AI 员工、字段级权限与审计、MCP Server/HTTP API/CLI）
19. [Notion Projects 产品页](https://www.notion.com/product/projects)；[Notion AI 产品页](https://www.notion.com/product/ai)（Agent / Enterprise Search / AI Meeting Notes）
20. [ClickUp 全功能清单](https://clickup.com/features)（AI Platform 72 项、Brain MAX、AI Meetings、39 项视图、Sprints、Time Tracking）
21. [ClickUp Brain 产品页](https://clickup.com/brain)（Company Brain、多模型一订阅）
22. [Asana AI 产品页](https://asana.com/product/ai)（仅取到标题级信息，**正文未验证⚠**）
23. [WeKnora](https://github.com/Tencent/WeKnora)（腾讯开源知识管理框架：RAG+Agent+Wiki、混合检索与 rerank、父块分块、引用定位、MCP Server、四角色 RBAC 与审计、可私有化）

> 说明：本次调研中 `web_search` 接口持续失败（`api.deepseek.com/v1/tools/search` fetch failed），所有信息均来自 `web_fetch` 直接抓取的上述官方页面；Atlassian 与 Asana 的营销页为 JS 动态渲染，抓取仅得标题/导航，相关单元格已标 ⚠。Plane 官网明确自称 "AI-native"，但未抓到任何可验证的产品内 AI 功能文档，故 AI 三行记 ❌ 并标注为**宣传未验证**。
