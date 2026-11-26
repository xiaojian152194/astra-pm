# Astra PM · 星舟项目管理

> AI 原生、可私有化部署的项目管理系统。协作主干对齐 Plane / Linear，AI 与知识库是一等公民，模型与数据全部留在自己机房。

![status](https://img.shields.io/badge/build-passing-brightgreen) ![java](https://img.shields.io/badge/Java-17-orange) ![spring](https://img.shields.io/badge/Spring%20Boot-3.3-6DB33F) ![vue](https://img.shields.io/badge/Vue-3.5-42B883)

---

## 1. 它解决什么问题

中小研发/交付团队的三件事一直是割裂的：**项目协作**在 Jira/Plane，**AI 能力**在 ChatGPT，**知识沉淀**在 Confluence/网盘。
Astra PM 把三者合成一条链路：

- 任务、看板、甘特、工时、里程站在一个系统里，数据不出内网；
- AI 助手**直接读写你家的任务数据**（function calling，继承当前用户权限），不是外挂个对话框；
- 知识库交给 [WeKnora](https://github.com/Tencent/WeKnora)，本项目只做适配层——文档解析、向量化、RAG 都不重复造。

三个差异化：

| 差异点 | 说明 |
| --- | --- |
| 换模型只改三行配置 | `base_url` / `model` / `api_key`，DeepSeek、通义、智谱、Ollama、vLLM 都能接，设置页里改完立即生效 |
| 知识库是项目实体的副产物 | 知识库可绑定到项目，RAG 回答带 chunk 级引用 |
| 权限不越界 | AI 工具调用走同一套工作区 RBAC，VIEWER 让 AI 改数据会被拒绝 |

## 2. 功能清单

**协作**
- 工作区（多租户隔离）+ 5 级角色：OWNER / ADMIN / PM / MEMBER / VIEWER
- 项目、项目成员、里程碑、迭代（Sprint）
- 任务/子任务、类型（任务/缺陷/需求/史诗）、优先级、状态机、标签、指派、起止日期、估算
- 三视图：看板（跨列拖拽 + 列内重排）、列表（服务端筛选/排序/分页）、甘特时间线
- 评论与 @提及（自动站内通知）、活动流、站内通知 + Webhook（企微/飞书/钉钉/通用 JSON）
- 工时登记、按人/按任务汇总、燃尽图

**AI**
- 对话助手：SSE 流式输出，可见工具调用过程，最多 5 轮工具编排
- 11 个工具：查项目/查任务/建任务/改状态/指派/评论/团队负载/知识库检索……
- 一次性生成能力：需求 → 任务拆解（预览后一键入库）、周报生成、风险扫描
- AI 用量审计（token / 耗时 / 成功率）

**知识库**
- WeKnora 适配：知识库列表/创建、文档列表与解析状态（**只读**）、语义检索、RAG 问答（SSE，Markdown 渲染 + chunk 级引用）
- 文档的**上传与解析统一在 WeKnora 后台**完成，本系统不再重复实现上传入口
- 项目级绑定，API Key 只在服务端

**平台**
- **用户管理（仅系统管理员）**：账号创建、启停用、重置密码、**删除账号**（级联清理成员关系与工时，指派任务转为未指派）、授予管理员；**自助注册已关闭**，所有账号统一由管理员开通
- **工作区管理（仅系统管理员）**：跨租户查看全部工作区（含成员/项目/任务数）、新建、编辑、转移所有者、归档/恢复、**彻底删除**（级联清理全部业务数据）
- 数据隔离：普通用户只能看到自己加入的工作区及其项目；系统管理员可切换到任意工作区查看项目
- 附件：本地磁盘 / MinIO 双后端
- 配置热更新（模型、知识库、Webhook），密钥只回掩码
- OpenAPI 文档、Docker Compose 一键部署、演示种子数据

## 3. 技术架构

```
浏览器  Vue 3.5 + Vite + Pinia + antdv-next
   │  /api/**  JWT + X-Workspace-Id
   ▼
Spring Boot 3.3 (Java 17, context-path=/api)
   Controller → Service → Repository (JPA)
   ├── security  JwtAuthFilter + MembershipService（工作区级 RBAC）
   ├── ai        LlmClient(OpenAI 兼容) + AiToolRegistry + SseEmitter
   ├── kb        WeKnoraClient(HTTP/SSE 代理) + KbBinding
   ├── storage   LocalStorage / MinIO（同一接口）
   └── notify    NotificationService + WebhookSender
   │
   ├── H2 文件库（开发默认，零依赖） / PostgreSQL（生产）
   └── WeKnora（外部服务，/api/v1，X-API-Key）
```

设计细节与取舍见 [`docs/specs/2026-11-18-ai-pm-design.md`](docs/specs/2026-11-18-ai-pm-design.md)，接口契约见 [`docs/api-contract.md`](docs/api-contract.md)。

## 4. 快速开始

### 4.1 环境

| 依赖 | 版本 | 说明 |
| --- | --- | --- |
| JDK | **17+** | 必须，项目用到 record / 文本块 |
| Maven | 3.9+ | 或直接用 IDE 内置 |
| Node.js | 20+（推荐 22） | 前端构建 |
| WeKnora | 可选 | 不装则知识库页面显示「未连接」，不影响其它功能 |

```powershell
# 确认版本
java -version      # 期望 17.x
node -v            # 期望 v20+
```

### 4.2 启动后端（默认 8080，H2 文件库，自动建表 + 播种演示数据）

```powershell
cd backend
mvn spring-boot:run
```

启动后：
- API：http://127.0.0.1:8080/api
- 健康检查：http://127.0.0.1:8080/api/actuator/health
- 接口文档：http://127.0.0.1:8080/api/docs
- H2 控制台：http://127.0.0.1:8080/api/h2-console （JDBC URL `jdbc:h2:file:./data/astra-pm`）

### 4.3 启动前端（默认 5173）

```powershell
cd frontend
npm install
npm run dev
```

打开 http://127.0.0.1:5173 。

### 4.4 账号与演示数据

> **系统不开放自助注册。** 登录页只有登录表单；账号由系统管理员在「用户管理」中创建，创建后把一次性初始密码转交本人，对方登录后自行修改密码。

内置管理员（启动时自动创建，可通过 `ADMIN_EMAIL` / `ADMIN_PASSWORD` 环境变量覆盖）：

| 账号 | 密码 | 角色 |
| --- | --- | --- |
| `admin@inspur.com` | `bsp@1&BSP@2` | 系统管理员 / 工作区所有者 |

其余为演示成员账号（密码统一 `Inspur@2026`）：

| 账号 | 角色 |
| --- | --- |
| `pm@inspur.com` | 项目经理（PM） |
| `dev1@inspur.com` | 成员（前端） |
| `dev2@inspur.com` | 成员（后端） |
| `viewer@inspur.com` | 只读（VIEWER） |

种子数据包含：1 个工作区「星舟科技」、3 个项目、42 个任务（含 5 个逾期、3 个本周到期）、6 个里程碑、3 个迭代、约 60 条工时、60+ 条评论、20 条活动、2 个 AI 会话。
想重新播种：停止后端 → 删除 `backend/data/astra-pm.mv.db` → 重启。

### 4.5 一键启动（开发）

```powershell
pwsh -File scripts\dev.ps1
```

### 4.6 没有 API Key 也能体验 AI

```powershell
node scripts\mock-llm.mjs
```

这是一个假的 OpenAI 兼容服务（监听 9911）。然后在「设置 → 模型」里填 `baseUrl = http://127.0.0.1:9911`、`model = mock-model`、`apiKey` 随便填，保存后再去 AI 助手页提问：它会先返回一次工具调用（`list_tasks`），再流式返回一段中文结论——用来验证「工具调用 → 流式输出 → 落库」整条链路，不需要真实模型。

## 5. 配置

### 5.1 接大模型

两种方式，**设置页改完立即生效，无需重启**：

- 页面：`设置 → 模型`
- 环境变量 / `application.yml`：

```yaml
astra:
  llm:
    base-url: https://api.deepseek.com   # 或 https://dashscope.aliyuncs.com/compatible-mode
    api-key: sk-xxxx
    model: deepseek-chat                 # 或 qwen-plus / glm-4 / qwen2.5:14b
    temperature: 0.3
```

常用组合：

| 用途 | base-url | model |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com` | `deepseek-chat` |
| **Ollama Cloud** | `https://ollama.com` | `gpt-oss:120b` / `gemma4:31b`（点「拉取模型」选） |
| Ollama 本地 | `http://127.0.0.1:11434` | `qwen2.5:14b` |
| 通义千问 | `https://dashscope.aliyuncs.com/compatible-mode` | `qwen-plus` |
| 智谱 | `https://open.bigmodel.cn/api/paas/v4` | `glm-4-plus` |
| 私有 vLLM | `http://gpu-node:8000` | 你的模型名 |

配好后在 `设置 → 模型 → 测试连接` 验证。

**关于 Ollama**：本系统走的是它的 OpenAI 兼容端点（`/v1/chat/completions`），所以云和本地是同一套配置方式：

- 云：Base URL 填 `https://ollama.com`，API Key 用 [ollama.com/settings/keys](https://ollama.com/settings/keys) 生成的 key（Bearer 认证）；
- 本地：Base URL 填 `http://127.0.0.1:11434`，API Key 随便填（本地不校验）；
- Base URL 写不写 `/v1`、`/api`、`/v1/chat/completions` 都行，后端会规范化，不会拼出 `/v1/v1`；
- 模型名不用猜：设置页点「**拉取模型**」直接从 `/v1/models` 拉列表（云模型不需要 `ollama pull`，本地模型需要先 pull）。

### 5.2 接 WeKnora 知识库

本系统默认占用 **8080**，而 WeKnora 官方镜像也默认 8080，同机部署请映射到别的端口（示例用 81/8081）：

```bash
docker run -d --name weknora -p 81:8080 \
  -v $PWD/weknora-data:/app/data \
  wechatopenai/weknora-app:latest
```

然后在 `设置 → 知识库` 填：

- **Base URL**：`http://服务器IP:81/api/v1`（带不带 `/api/v1` 都行，后端会自动补齐，不会重复拼）
- **API Key**：WeKnora 后台「API Key」页创建，能力需包含 `retrieve`（检索）+ `ingest`（上传）+ `chat`（问答）
- **Key 请求头**：默认 `X-API-Key`，除非你改过 WeKnora 的配置

几个容易踩的点：

| 现象 | 原因 / 处理 |
| --- | --- |
| 设置页点「测试连接」失败 | 现在是用**带鉴权地拉一次知识库列表**做探活，会明确区分 401（Key 无效）/ 403（能力不足）/ 404（路径不对）/ 连接失败 |
| PM 跑在 Docker 里，填 `127.0.0.1:81` 连不上 | 容器里的 `127.0.0.1` 是容器自己；改用服务器**内网 IP** 或 `host.docker.internal`（Linux 需 `--add-host=host.docker.internal:host-gateway`） |
| 检索/问答有结果但回答很短、报 "hit the model's per-response output limit" | 这是 WeKnora 侧模型输出长度限制，去 WeKnora 的模型配置里把 `max_tokens` 调大 |
| 知识库列表能看到但文档一直是 pending | 文档还在解析；解析中的文档页面会每 3 秒自动刷新一次状态，失败会显示 failed |
| 想加文档 / 删文档 | 在 **WeKnora 后台**上传与解析，本系统只读展示；页面右侧「查看文档」可看解析状态与引用来源 |

对接细节（含真实响应样例与坑位）见 [`docs/weknora-api-spec.md`](docs/weknora-api-spec.md)。

### 5.3 切 PostgreSQL

```powershell
$env:DB_DRIVER="org.postgresql.Driver"
$env:DB_URL="jdbc:postgresql://127.0.0.1:5432/astra"
$env:DB_USERNAME="astra"; $env:DB_PASSWORD="yourpass"
mvn spring-boot:run
```

### 5.4 附件存储

```powershell
# 本地磁盘（默认）
$env:STORAGE_TYPE="local"; $env:STORAGE_DIR="D:\astra-data\uploads"

# MinIO
$env:STORAGE_TYPE="minio"
$env:MINIO_ENDPOINT="http://127.0.0.1:9000"
$env:MINIO_ACCESS_KEY="minioadmin"; $env:MINIO_SECRET_KEY="minioadmin"; $env:MINIO_BUCKET="astra-pm"
```

## 6. 部署（Docker）

### 6.1 一体化镜像（推荐，一条命令）

一个容器里跑 nginx + 后端，默认 H2 文件库，不依赖任何外部服务：

```bash
# 在仓库根目录
docker build -t astra-pm:0.1.0 .

docker run -d --name astra-pm \
  -p 8080:80 \
  -v astra-data:/app/data \
  -e JWT_SECRET="换成你自己的 32 位以上随机串" \
  -e LLM_API_KEY="sk-xxxx" \
  astra-pm:0.1.0

# 打开 http://localhost:8080
```

或者用 compose：

```bash
cd deploy
docker compose -f docker-compose.single.yml up -d --build
```

镜像内部结构：`nginx` 监听 80（对外），静态资源在 `/usr/share/nginx/html`，`/api/` 反代到同容器的 `127.0.0.1:8081`（Spring Boot），数据落在卷 `/app/data`（H2 与附件）。容器自带 healthcheck（`/api/actuator/health`），入口脚本会先等后端就绪再起 nginx。

### 6.2 生产环境清单（重要）

镜像默认带 `SPRING_PROFILES_ACTIVE=prod`，**不会写入任何演示数据**：库里只有 `ADMIN_EMAIL` 这一个账号，0 个工作区、0 个项目、0 条任务；同时 H2 控制台与接口文档默认关闭。

| 项 | 怎么确认 / 怎么做 |
| --- | --- |
| 演示数据 | `SEED_ENABLED=false`（prod profile 已默认）。想验证：登录后「用户管理」只有 1 个账号、「工作区管理」为空 |
| 密钥 | `JWT_SECRET` 在 prod 下**没有默认值**，不配置会直接启动失败（故意如此，避免把开发密钥带上线），≥32 字符 |
| 管理员 | `ADMIN_EMAIL` / `ADMIN_PASSWORD` 决定首次启动创建谁；**登录后立刻去「用户管理」改密码** |
| 大模型 | `LLM_API_KEY` + `LLM_BASE_URL` + `LLM_MODEL`，或登录后在「设置 → 模型」里填（热生效） |
| 知识库 | `WEKNORA_BASE_URL` / `WEKNORA_API_KEY`，没接就保持空，页面会显示「未连接」 |
| 存储 | 生产建议 `STORAGE_TYPE=minio`；用本地存储必须给 `/app/data` 挂持久卷 |
| 备份 | 卷 `/app/data`（H2 库 + 附件）；切 PostgreSQL 则备份数据库 |
| 接口文档 | 需要时设 `API_DOCS_ENABLED=true`，否则 `/api/docs` 返回 404 |
| 首次使用 | 管理员登录后去「系统 → 工作区管理」建第一个工作区，再在「用户管理」建账号并分配角色 |

从演示库切生产：不要复用旧的 H2 文件/数据卷，直接给一个新卷（`-v astra-data:/app/data` 首次会自动创建空库）。本地开发想保留演示数据则不要设 `prod`，默认 `SEED_ENABLED=true`。

### 6.3 分离部署（后端 + 前端 nginx + PostgreSQL）

```bash
cd deploy
cp .env.example .env        # 填 JWT_SECRET / LLM_API_KEY / WEKNORA_API_KEY
docker compose up -d --build
```

- 前端 + nginx：http://服务器/ （80）
- 后端：http://服务器:8080/api
- PostgreSQL：`deploy/data/postgres`，首次启动自动建库建表并播种演示数据
- nginx 已对 `/api` 关闭 `proxy_buffering`，否则 AI 流式回答会「整段跳出」
- 两个服务都带 healthcheck；`docker compose logs -f backend` 看启动日志

### 6.4 镜像里可用的环境变量

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `JWT_SECRET` | 内置开发值 | **生产必须改**，≥32 字符 |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` / `DB_DRIVER` | H2 文件库 | 切 PG 时四个一起给 |
| `LLM_BASE_URL` / `LLM_MODEL` / `LLM_API_KEY` | deepseek | 也可启动后在「设置 → 模型」里改，热生效 |
| `WEKNORA_BASE_URL` / `WEKNORA_API_KEY` | 空 | 知识库服务地址 |
| `STORAGE_TYPE` / `STORAGE_DIR` / `MINIO_*` | local | 附件存储 |
| `JAVA_OPTS` | `-Xms256m -Xmx1g` | 容器内存小于 1G 时调小 `-Xmx` |

### 6.5 关于构建验证

本机没有安装 Docker，**镜像构建没有在本环境实跑过**。为降低风险，构建链路里两个关键产物都用等价命令验证了：

- `mvn -DskipTests package` → `astra-pm-0.1.0.jar`（78 MB），用 `java -jar` 在 8081 端口独立启动成功、health 200、登录成功；
- `npm run build` → `dist/`（56 个静态文件），资源路径为 `/assets/...`，接口走同源 `/api`。

镜像里的步骤与上述命令完全一致（相同的 `pom.xml`、相同的 `npm run build`、相同的 `nginx-allinone.conf` 反代规则）。另外可以用静态校验脚本检查 Docker 资产是否自洽：

```bash
python scripts/check-docker.py
# 校验 compose 能否解析、COPY 源文件是否存在、多阶段引用、端口一致性、缓存挂载是否声明
```

首次 `docker build` 如果卡在拉基础镜像，配置一下镜像加速即可。

### 6.6 构建太慢怎么办

**为什么慢**（按影响排序）：

1. **基础镜像首次拉取**：`maven:3.9-eclipse-temurin-17`（约 500 MB）+ `eclipse-temurin:17-jre-jammy`（约 280 MB）+ `node:22-alpine`（约 50 MB），合计 800 MB 以上，网络差时这一步就要几分钟。
2. **容器里第一次拉依赖**：Maven 依赖约 150 MB、npm 依赖约 200 MB，默认从国外源下载。
3. **老式全量重建**：每次改一行代码都把依赖重下一遍。

**已经做的优化**：用 BuildKit 缓存挂载把依赖层持久化，源码改动不会重下依赖。

```dockerfile
RUN --mount=type=cache,target=/root/.m2/repository mvn ... dependency:go-offline
RUN --mount=type=cache,target=/root/.npm npm ci --registry=https://registry.npmmirror.com
```

- Maven 走阿里云（**在镜像里直接生成 `settings.xml`**，不依赖仓库里的额外文件，避免构建上下文缺文件导致 COPY 失败），npm 走 `npmmirror`
- `pom.xml` / `package.json` 先单独 COPY，改 `src/` 不会让依赖层失效
- 根目录 `.dockerignore` 排除了 `node_modules`、`target`、`data`，构建上下文从几百 MB 降到几 MB

**预期耗时**：首次 5~10 分钟（取决于拉镜像速度），之后改代码重建 **40~90 秒**。

**还是慢就按这几点排查**：

```bash
# 1. 先确认 BuildKit 生效（缓存挂载依赖它）
docker buildx version

# 2. 预先拉好基础镜像，让 build 的计时更真实
docker pull node:22-alpine
docker pull maven:3.9-eclipse-temurin-17
docker pull eclipse-temurin:17-jre-jammy

# 3. 看卡在哪一层
docker build --progress=plain -t astra-pm:0.1.0 . 2>&1 | tail -40

# 4. npm 换源（默认已是 npmmirror，内网 Nexus 可覆盖）
docker build --build-arg NPM_REGISTRY=https://registry.npmmirror.com -t astra-pm:0.1.0 .
```

**不想等 Docker 的应急做法**：本机已经装好 JDK17/Node 的话，直接跑和镜像里完全等价的两条命令，产物可以手动塞进镜像或直接部署：

```bash
cd backend && mvn -DskipTests package   # → target/astra-pm-0.1.0.jar
cd frontend && npm run build            # → dist/
```

### 6.7 常见构建报错对照

| 报错 | 原因 | 处理 |
| --- | --- | --- |
| `failed to compute cache key: "/backend/xxx": not found` | 构建上下文不是仓库根目录，或上下文里缺文件 | 必须在**仓库根目录**执行 `docker build .`；用 `docker build --progress=plain . 2>&1 \| head -20` 看 `transferring context` 的大小，只有几 KB 就说明目录不对 |
| `the --mount option requires BuildKit` | Docker 版本旧 / 没开 BuildKit | `DOCKER_BUILDKIT=1 docker build ...`，或升级 Docker（23+ 默认开启） |
| `apt-get update` 那层失败 | 容器内 DNS / 网络策略不通 | 配宿主机 DNS 或镜像加速；内网可加 `--network=host` |
| `COPY --from=api ... not found` | 前一阶段构建其实失败了，日志在上面 | 往上翻找第一个真正的错误，通常就是上表某一条 |

> 镜像里的 Maven `settings.xml` 是在构建过程中用 `printf` 直接生成的，不依赖仓库里的任何额外文件——这样即使构建上下文不完整，也不会在 `COPY` 阶段报 `not found`。想换源改 Dockerfile 里的 `MAVEN_MIRROR_URL`（`--build-arg` 亦可）。

## 7. 目录结构

```
PM/
├── backend/                 Spring Boot 3（Java 17）
│   ├── src/main/java/com/astra/pm/
│   │   ├── auth/ user/ workspace/        鉴权、用户、多租户
│   │   ├── project/ task/                项目、任务、看板、甘特
│   │   ├── milestone/ worklog/ dashboard/ 里程碑、迭代、工时、仪表盘
│   │   ├── ai/                           LLM 客户端、工具注册、SSE、提示词
│   │   ├── kb/                           WeKnora 适配器
│   │   ├── attachment/ storage/          附件与存储后端
│   │   ├── notification/ activity/       通知、Webhook、活动流
│   │   ├── setting/ common/ config/      配置热更新、统一响应、安全
│   │   └── seed/                         演示数据
│   └── src/main/resources/application.yml
├── frontend/                Vue 3 + Vite + antdv-next
├── deploy/                  docker-compose / nginx / Dockerfile
├── docs/                    设计文档、接口契约、调研报告
└── scripts/dev.ps1          一键启动
```

## 8. 已知限制 / 下一步

- 一期不做：关键路径与成本核算、低代码引擎、IM/音视频、自研向量库（交 WeKnora）。
- 列表与看板的任务 DTO 会按任务各查一次子任务数/评论数/工时，任务量上千后建议改为批量聚合（已在代码注释标注）。
- 甘特图为一期轻量实现（月刻度 + 拖拽改期），不支持依赖连线。
- MCP 双向（对外做 Server，对内做 Client 接 Git/CI）已在设计文档预留，尚未实现。
- 移动端仅做了响应式收缩，未做独立移动端适配。

## 9. 自测记录

| 验证项 | 方式 | 结果 |
| --- | --- | --- |
| 后端编译 | `mvn -B -DskipTests compile` | BUILD SUCCESS |
| 前端构建 | `npm run build`（含 `vue-tsc`） | ✓ built，0 type error |
| 接口冒烟 | 登录 → 建项目 → 建任务 → 看板拖拽 → 评论 → 记工时 → 仪表盘 → 附件 → AI SSE | 全部 `code=0`，任务编号 `MOB-14` 正常递增 |
| 账号体系 | 注册接口 → 401；管理员建号 → 新号可登录；非管理员访问 `/admin/users` → 403；停用后登录 → 403；添加未开通账号 → 404 带中文提示；删除账号 → 任务变未指派、账号从列表消失；删除自己 → 400 | 全部符合预期 |
| 租户隔离 | 新建「隔离测试空间」并建项目/任务/评论/工时/标签/里程碑/迭代；普通成员看不到该工作区、直接带 header 访问 → 403；管理员列表看到 2 个工作区、成员只看得到自己的；彻底删除后工作区与项目全部消失、无外键残留 | 全部符合预期 |
| 页面 E2E | `node scripts/e2e-smoke.mjs`（Chrome headless + CDP，13 个页面 + 抽屉交互 + 用户/工作区管理结构探针 + 侧栏折叠） | **17/17 通过**，0 console error、0 页面异常、无横向溢出 |
| 生产模式 | `SPRING_PROFILES_ACTIVE=prod` + 空库启动：账号 1 个、工作区 0、项目 0；`/api/docs` 与 `/api/h2-console` 均 404；缺 `X-Workspace-Id` 返回 400（原来是 500） | 全部符合预期 |
| 首次使用 | `node scripts/e2e-firstrun.mjs`（空库 + 管理员登录）：工作台与项目页都给出「去创建工作区」引导，工作区管理页显示空态 | **3/3 通过**，0 页面异常 |
| AI 链路 | `node scripts/mock-llm.mjs` 假模型 + `POST /ai/chat` | `tool(running) → tool(done) → delta × N → usage → done` 事件齐全 |
| 知识库降级 | 未部署实例时访问 | `/kb/health` 返回 `connected=false` + 中文原因，前端整页空态 + 「去设置」 |

> 注意：WeKnora 的检索/问答实现严格按官方文档（见 `docs/weknora-api-spec.md`），但**没有对真实 WeKnora 实例做过联调**。上线前请按 5.2 起一个实例，跑一遍「上传文档 → 检索 → 问答」再放量。

## 10. 文档索引

| 文档 | 内容 |
| --- | --- |
| [`docs/specs/2026-11-18-ai-pm-design.md`](docs/specs/2026-11-18-ai-pm-design.md) | 设计文档：架构、数据模型、权限、AI 层、里程碑 |
| [`docs/api-contract.md`](docs/api-contract.md) | 后端接口契约（前后端共同遵守） |
| [`docs/weknora-api-spec.md`](docs/weknora-api-spec.md) | WeKnora 对接规范（含鉴权、SSE、上传、检索字段取证） |
| [`docs/competitive-analysis.md`](docs/competitive-analysis.md) | 竞品功能矩阵与取舍依据 |

## 11. 许可证

内部项目，未指定开源许可前请勿外发。
