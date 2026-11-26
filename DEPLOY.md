# Astra PM 部署手册（生产）

> 适用版本：`0.1.0`　｜　交付物：源码 + 预构建产物（jar / dist）　｜　数据库：默认 H2 文件库，可切 PostgreSQL

---

## 0. 先把这三件事确定下来

| 项 | 说明 |
| --- | --- |
| 服务器架构 | `amd64` 还是 `arm64`？本机打的镜像和 `prebuilt/` 里的包都是 **x64**，arm 服务器请走「B 服务器构建」 |
| 对外端口 | 默认映射 `8080:80`（容器内 nginx 80）。要 80 直接对外就改成 `-p 80:80` |
| 是否已有 WeKnora | 有的话准备 baseUrl（如 `http://117.73.22.90:81/api/v1`）和 API Key；没有就先空着，页面会显示「未连接」，不影响其它功能 |

---

## 1. 三条部署路线，选一条

| 路线 | 适用 | 服务器要求 | 耗时 |
| --- | --- | --- | --- |
| **A. 镜像离线传输（推荐）** | 服务器拉不到 Docker Hub / 拉镜像很慢 | 只要 `docker`，**不需要外网** | 本机 build 5~10 分钟 + 上传 |
| B. 服务器在线构建 | 服务器能正常拉镜像 | `docker` + 外网 | 首次 5~10 分钟 |
| C. 不用 Docker | 服务器已有 JDK17 和 nginx | `java` 17+、`nginx` | 1 分钟 |

> 之前你在服务器上卡在 `eclipse-temurin:17-jre-jammy` 下载不动，属于路线 B 的网络问题。**建议直接走 A**。

---

## 2. 路线 A：本机构建镜像 → 传到服务器 → 直接跑

前提：**本机**（你现在的 Windows 开发机）装好 Docker Desktop。

```bash
# 1) 在仓库根目录构建（必须在根目录，能同时看到 backend/ frontend/ deploy/）
docker build -t astra-pm:0.1.0 .

# 2) 导出成 tar（约 300~400 MB）
docker save astra-pm:0.1.0 -o astra-pm-0.1.0.tar

# 3) 上传到服务器
scp astra-pm-0.1.0.tar user@117.73.22.90:/opt/

# 4) 服务器上导入并启动
ssh user@117.73.22.90
cd /opt
docker load -i astra-pm-0.1.0.tar

docker run -d --name astra-pm --restart unless-stopped \
  -p 8080:80 \
  -v /opt/astra-data:/app/data \
  -e JWT_SECRET="换成 32 位以上的随机串" \
  -e ADMIN_EMAIL="admin@inspur.com" \
  -e ADMIN_PASSWORD="bsp@1&BSP@2" \
  -e LLM_BASE_URL="https://api.deepseek.com" \
  -e LLM_MODEL="deepseek-chat" \
  -e LLM_API_KEY="sk-你的模型key" \
  -e WEKNORA_BASE_URL="http://117.73.22.90:81/api/v1" \
  -e WEKNORA_API_KEY="sk-你的知识库key" \
  astra-pm:0.1.0
```

打开 `http://117.73.22.90:8080` 就是登录页。

> 镜像默认 `SPRING_PROFILES_ACTIVE=prod`：**不写入任何演示数据**，库里只有 `ADMIN_EMAIL` 这一个账号，H2 控制台和 `/api/docs` 都关闭。

---

## 3. 路线 B：服务器上直接构建

```bash
# 把整个源码包解压到 /opt/astra-pm，然后
cd /opt/astra-pm
docker build -t astra-pm:0.1.0 .

docker run -d --name astra-pm --restart unless-stopped \
  -p 8080:80 -v /opt/astra-data:/app/data \
  -e JWT_SECRET="..." -e ADMIN_PASSWORD="..." -e LLM_API_KEY="..." \
  astra-pm:0.1.0
```

如果卡在拉基础镜像，先单独拉（或先配镜像加速器）：

```bash
docker pull node:22-alpine
docker pull maven:3.9-eclipse-temurin-17
docker pull eclipse-temurin:17-jre-jammy
```

---

## 4. 路线 C：不用 Docker（jar + nginx）

包里已带构建好的产物，服务器只要装 JDK17 与 nginx：

```bash
# 1) 后端
mkdir -p /opt/astra-pm/data /opt/astra-pm/uploads
cd /opt/astra-pm
SPRING_PROFILES_ACTIVE=prod \
JWT_SECRET="32 位以上随机串" \
SERVER_PORT=8081 \
DB_URL="jdbc:h2:file:/opt/astra-pm/data/astra-pm;AUTO_SERVER=TRUE" \
STORAGE_DIR=/opt/astra-pm/uploads \
nohup java -Xms256m -Xmx1g -jar prebuilt/astra-pm-0.1.0.jar > /var/log/astra-pm.log 2>&1 &

# 2) 前端：把 prebuilt/dist 交给 nginx，反代 /api 到 127.0.0.1:8081
cp -r prebuilt/dist/* /usr/share/nginx/html/
cp deploy/nginx-allinone.conf /etc/nginx/conf.d/astra-pm.conf   # 里面已经是 127.0.0.1:8081
nginx -t && nginx -s reload
```

生产建议用 systemd 管住后端进程，别用 nohup：

```ini
# /etc/systemd/system/astra-pm.service
[Unit]
Description=Astra PM
After=network.target

[Service]
User=astra
WorkingDirectory=/opt/astra-pm
Environment=SPRING_PROFILES_ACTIVE=prod
Environment=SERVER_PORT=8081
Environment=JWT_SECRET=换成你的
Environment=DB_URL=jdbc:h2:file:/opt/astra-pm/data/astra-pm;AUTO_SERVER=TRUE
Environment=STORAGE_DIR=/opt/astra-pm/uploads
ExecStart=/usr/bin/java -Xms256m -Xmx1g -jar /opt/astra-pm/prebuilt/astra-pm-0.1.0.jar
Restart=always

[Install]
WantedBy=multi-user.target
```

---

## 5. 生产环境变量（按需）

| 变量 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `JWT_SECRET` | ✅ | 无（prod 下不设会启动失败） | ≥32 字符随机串，泄漏等于会话可伪造 |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | ✅ | `admin@inspur.com` / `bsp@1&BSP@2` | 首次启动创建的管理员；**登录后立刻改密码** |
| `LLM_BASE_URL` / `LLM_MODEL` / `LLM_API_KEY` | 建议 | deepseek | 也可登录后在「设置 → 模型」填，热生效 |
| `WEKNORA_BASE_URL` / `WEKNORA_API_KEY` | 可选 | 空 | 也可在「设置 → 知识库」填 |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` / `DB_DRIVER` | 可选 | H2 | 切 PostgreSQL 时四个一起给 |
| `STORAGE_TYPE` | 可选 | local | 附件量大建议 `minio` |
| `JAVA_OPTS` | 可选 | `-Xms256m -Xmx1g` | 机器内存 <2G 时把 `-Xmx` 调小 |

> **不要把 API Key 写进镜像或提交到仓库**。本包不包含任何密钥。

---

## 6. 首次登录后要做的 5 件事

1. 用管理员账号登录，右上角 → 个人资料 → **改密码**；
2. 「系统 → 工作区管理」→ **新建工作区**（生产库是空的，没有工作区什么都看不到）；
3. 「系统 → 用户管理」→ **新建账号**：填邮箱/姓名，密码留空则自动生成，弹窗里的初始密码只显示一次；可顺手勾选「加入工作区 + 角色」；
4. 「设置 → 模型」填模型参数 → **测试连接**；
5. 「设置 → 知识库」填 WeKnora 地址与 Key → **测试连接**，成功后去「知识库」页把知识库**绑定到项目**，AI 对话就能按项目检索。

---

## 7. 部署后验证清单

```bash
# ① 健康检查
curl -s http://127.0.0.1:8080/api/actuator/health          # {"status":"UP"}

# ② 登录（应该返回 token，而不是 401）
curl -s -X POST http://127.0.0.1:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@inspur.com","password":"你的密码"}'

# ③ 生产模式确认：接口文档应当 404
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8080/api/docs

# ④ 知识库连通（把 token、workspaceId 换成真实的）
curl -s http://127.0.0.1:8080/api/kb/health \
  -H "Authorization: Bearer <token>" -H "X-Workspace-Id: <id>"
```

页面侧：登录页不再有注册入口 → 登录 → 工作台提示「还没有工作区」→ 建工作区 → 建项目 → 建任务（看板应立即出现，不用刷新）→ 切「列表 / 甘特 / 概况」四个页签都应有数据。

`docker logs -f astra-pm` 可看启动日志；启动约 15~25 秒（首次要建表）。

---

## 8. 数据、备份、升级

- **数据都在一个卷**：`/app/data`（H2 库文件 + 上传的附件），建议映射到宿主机目录，如 `-v /opt/astra-data:/app/data`；
- 备份：停容器前直接 `tar czf astra-data-$(date +%F).tgz /opt/astra-data`，或热备时用 H2 的 `AUTO_SERVER` 连上去 `BACKUP TO`；
- 升级：`docker load` 新镜像 → `docker rm -f astra-pm` → 用同样的 `-v` 和 `-e` 重新 `docker run`，数据不丢；
- 切 PostgreSQL 时不要直接改 `DB_URL` 就上线（旧数据还在 H2 里），需要单独做一次数据迁移。

---

## 9. 回滚

镜像按版本打标签（`astra-pm:0.1.0`、`astra-pm:0.1.1`…），回滚就是：

```bash
docker rm -f astra-pm
docker run -d --name astra-pm ... astra-pm:0.1.0   # 换回旧 tag，卷不变
```

---

## 10. 常见故障

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `docker run` 起不来，日志说 `JWT_SECRET` 相关 | prod profile 不提供默认密钥 | 加 `-e JWT_SECRET=...` |
| 页面能开，接口全 502/404 | nginx 反代端口与后端不一致 | 容器内后端是 `8081`，`deploy/nginx-allinone.conf` 已写死；自己改过就同步改 |
| AI 回答不流式、一次性蹦出来 | 反代开了 buffering | 本包 nginx 配置已 `proxy_buffering off`；若外面还套一层网关，那一层也要关 |
| 知识库「测试连接」401 | Key 无效 / 不属于该空间 | 去 WeKnora 后台重新生成，能力要含 retrieve/ingest/chat |
| 知识库连接超时 | PM 在容器里，填了 `127.0.0.1` | 改成宿主机内网 IP，或 `--add-host=host.docker.internal:host-gateway` |
| 知识库能连但回答很短 / 提示 output limit | WeKnora 侧模型 `max_tokens` 太小 | 去 WeKnora 模型配置调大 |
| 上传附件 413 | 反代或后端限制 | 后端 100MB，nginx 已配 `client_max_body_size 120m` |
| 容器时区不对 | 未继承 TZ | 镜像已设 `Asia/Shanghai`，自建镜像记得加 |

---

## 11. 安全检查表（上线前过一遍）

- [ ] `JWT_SECRET` 已换成随机串，不是示例值
- [ ] 管理员初始密码已修改
- [ ] 服务器安全组只放行必要端口（80/8080、WeKnora 的 81），数据库端口不要暴露
- [ ] `/opt/astra-data` 在磁盘监控与备份计划里
- [ ] 已确认 `/api/docs` 返回 404（或明确需要才开 `API_DOCS_ENABLED=true`）
- [ ] 没有把 API Key、密码写进 Dockerfile、镜像或 git 仓库
