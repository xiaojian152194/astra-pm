# WeKnora HTTP API 对接规范（PM 系统专用）

> 只覆盖 PM 系统需要的两条链路：**知识检索** 与 **流式问答**。每条事实标来源号（见 §12）。取证 2026-11-18，仓库 `main` 分支；旧 `docs/api/*` 已 404，全部取自 `website-docs/`。

## 1. Base URL 与端口

| 项 | 值 | 来源 |
| --- | --- | --- |
| 版本前缀 | 全部业务接口在 `/api/v1` 下（`r.Group("/api/v1")`） | S1 |
| 后端 | app 容器 `8080`，宿主机 `${APP_PORT:-8080}:8080` | S7 |
| 前端 | nginx `${FRONTEND_PORT:-80}:80`，把 `/api/` 反代到 app | S7 |
| 直连 / 反代 | `http://<host>:8080/api/v1` / `http://<host>/api/v1` | S1/S7 |
| 健康检查 | `GET /health`（免认证）→ `{"status":"ok"}` | S1 |
| Swagger | `/swagger/index.html` 仅 `GIN_MODE != release` 注册；Compose 默认 release → 不可用 | S1/S7 |

`WEKNORA_BASE_URL` **必须自带 `/api/v1`、不以 `/` 结尾**（S8 是 `baseUrl + path` 拼接）：`export BASE=http://localhost:8080/api/v1`

## 2. 鉴权

认证按 **JWT → API Key** 顺序尝试（S1）；Embed token / MCP 端点令牌 PM 不用。

**API Key（PM 后端首选）**：请求头 `X-API-Key: <api_key>`
- 空间级 key：`POST /api/v1/tenants/:id/api-keys` 创建，绑定单一空间；带指向别处的 `X-Tenant-ID` → 403（S1）。平台级 key：`POST /api/v1/system/admin/api-keys`，**必须带 `X-Tenant-ID`**，否则 409 `TENANT_REQUIRED`（S1）。
- APIKeyGate 默认拒绝：路由未声明策略则任何 key 都 403。能力常量 `retrieve`(检索/读)、`ingest`(上传/删)、`chat`(会话问答)、`manage_kbs`(库生命周期)、`message_history`、`manage_models`；`full_access:true` 全权。推荐 `{"capabilities":["retrieve","ingest","chat"],"knowledge_base_ids":["kb-1"]}`，纯内网可 `full_access:true`（S1）。

**JWT（只用于建 key/管理）**：`Authorization: Bearer <access_token>`。`POST /auth/login`（`email`、`password`）返回 `token`/`refresh_token`；刷新 `POST /auth/refresh`，body 字段是驼峰 **`refreshToken`**（S5）。

**租户/空间 ID**：workspace key **可不传** `X-Tenant-ID`（空间由 key 决定，传则必须一致）；JWT 不传则用 token 内 `tenant_id`（S1）。取 id：`GET /tenants` → `data.items[].id`（API key 需 `manage_tenant_settings`，S4）。

```bash
curl -s -X POST $BASE/auth/login -H 'Content-Type: application/json' -d '{"email":"a@b.com","password":"Passw0rd1"}'
curl -s -X POST $BASE/tenants/1/api-keys -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"pm-backend","capabilities":["retrieve","ingest","chat"],"knowledge_base_ids":["kb-1"]}'
curl -s $BASE/knowledge-bases -H "X-API-Key: $API_KEY"
```

## 3. 统一响应包、错误码、分页、限流

成功：`{"success":true,"data":{...}}`；列表另在顶层带 `total`/`page`/`page_size`（S1）。失败：`{"success":false,"error":{"code":1003,"message":"...","details":null}}`（S1）。
中间件层（认证/RBAC）直接回 `{"error":"..."}`，部分带字符串 code，如 `{"code":"TENANT_REQUIRED"}`（S1）。
例外：`/system/admin/*` 部分返回裸数组，`/system/info` 用 `{"code":0,"msg":"success",...}`（S1）。**不是 `code/data/message` 三段式**；判断顺序：HTTP 状态码 → `success` → `error.message`。

| code | 含义 | HTTP | code | 含义 | HTTP |
| --- | --- | --- | --- | --- | --- |
| 1000 | 请求错误 | 400 | 1005 | 冲突（如重复文件） | 409 |
| 1001 | 未认证 | 401 | 1006 | 限流/配额超限 | 429 |
| 1002 | 无权限（含 key 超 KB 白名单） | 403 | 1007/1008 | 内部错误/暂不可用 | 500/503 |
| 1003 | 资源不存在 | 404 | 1010 | 参数校验失败 | 400 |

- 分页：`page` 默认 1，`page_size` 默认 20、上限 100，越界返 1010；业务接口**无全局限流**，仅公开邀请/Embed 路由有 IP 限流（S1）。重复上传返回 **409 且 `data` 带已存在的 Knowledge**，可直接复用其 id（S3）。

## 4. SSE 流式协议（原始格式）

聊天接口返回 `text/event-stream`，响应头含 `Cache-Control: no-cache`、`Connection: keep-alive`、`X-Accel-Buffering: no`（S1）。

```
event: message
data: {"id":"req-1","response_type":"answer","content":"退","done":false}
event: message
data: {"id":"req-1","response_type":"references","done":true,"knowledge_references":[{...}]}
event: message
data: {"id":"req-1","response_type":"complete","done":true,"finish_reason":"stop"}
```

- `data:` 后是 `types.StreamResponse` JSON（S1）：`id`、`response_type`、`content`、`done`、`knowledge_references`、`tool_calls`、`data`、`session_id`、`assistant_message_id`、`usage`、`finish_reason`。
- `response_type`：`answer`/`references`/`thinking`/`tool_call`/`tool_result`/`command_output`/`reflection`/`session_title`/`agent_query`/`error`/`complete` 等（S1）。
- **结束标记**：正常以 `response_type:"complete"`（`done:true`）终止；整轮失败以 `"error"`（`done:true`）终止（S1）。工具失败是 `tool_result` + `data.success=false`，**不等于**整轮失败（S2）。
- **`[DONE]` 不是协议的一部分**：官方 TS 客户端只是把它与空 `data:` 一并忽略（S8）。可容错跳过，**不得**作为完成条件。客户端应忽略 `event:`/`id:`/空行，只处理 `data:` 行（S8 即如此）；`answer.content` 是**增量**，需自行拼接。
- 续传：`GET /api/v1/sessions/continue-stream/:session_id?message_id=<assistant_message_id>`（重放 + 100ms 轮询，S1/S2）；停止：`POST /api/v1/sessions/:session_id/stop`，body `{"message_id":"m-1"}`（S2）。

## 5. 知识库

| 方法 | 路径 | 要点 |
| --- | --- | --- |
| GET | `/knowledge-bases` | 可选 `agent_id`、`creator=mine\|others`；`data:[KnowledgeBase]` + 分页字段 |
| POST | `/knowledge-bases` | `name` 必填；`type`=`document`(默认)/`faq`/`wiki`；可选 `description`、`embedding_model_id`、`chunking_config`；→201 |
| GET | `/knowledge-bases/:id` | 详情（共享库含 `my_permission`） |
| DELETE | `/knowledge-bases/:id` | → `{"success":true,"message":"..."}` |

权限：读 Viewer+；建 Contributor+；改/删「创建者 OR Admin+」。API key：读需 `retrieve`、内容写需 `ingest`、生命周期需 `manage_kbs`（S3）。
**注意**：`embedding_model_id` 在库内已有文档后不可改，`vector_store_id` 仅创建时可指定（S3）——PM 建档前先定模型。

## 6. 知识（文档）导入与管理

**上传文件（multipart，主用）**：`POST /knowledge-bases/:id/knowledge/file`（S3）

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `file` | 是 | 文件本体 |
| `fileName` | 否 | 自定义名或相对路径 `docs/spec/design.md`；**目录归类也走这里** |
| `metadata` | 否 | JSON 字符串 |
| `enable_multimodel` | 否 | 多模态开关 |
| `tag_ids` / `channel` | 否 | 逗号分隔标签 / 摄取渠道 |
| `process_config` | 否 | JSON 字符串（`summary_enabled`、`chunking_config`、`parser_engine_overrides` 等） |

```bash
curl -X POST $BASE/knowledge-bases/kb-1/knowledge/file -H "X-API-Key: $API_KEY" \
  -F 'file=@./manual.pdf' -F 'fileName=项目A/需求/manual.pdf'
```
**没有 `folder_path` 上传字段**，归类靠 `fileName` 的路径；移动已有文档用 `POST /knowledge/folder`（`kb_id`、`knowledge_ids`、`folder_path`）。

- **URL 导入**：`POST /knowledge-bases/:id/knowledge/url`，JSON `url` 必填，可选 `file_name`/`file_type`/`title`/`enable_multimodel`/`tag_ids`/`channel`/`process_config` → 201（S3）。
- **手工 MD**：`POST /knowledge-bases/:id/knowledge/manual`，`title`/`content`/`status`=`draft`\|`publish`（S3）。
- **列表**：`GET /knowledge-bases/:id/knowledge`，参数 `page`、`page_size`、`parse_status`、`folder_path`、`folder_recursive`、`keyword`、`file_type`、`sort_by`=`created_at\|updated_at\|file_name`、`sort_order`（S3）。
- **详情/批量/目录**：`GET /knowledge/:id`、`GET /knowledge/batch?ids=k-1&ids=k-2`、`GET /knowledge-bases/:id/knowledge/folders`。
- **删除**：`DELETE /knowledge/:id` **异步**，返回 `data.task_id`，不代表已删完；批量 `POST /knowledge/batch-delete`（≤200）；清空整库 `DELETE /knowledge-bases/:id/knowledge`（仅 full-access key）。

**解析状态**：`Knowledge.parse_status` ∈ `pending`/`processing`/`completed`/`failed`（列表过滤口径，S3）；批量接口描述里另有 **`finalizing`**（后处理未结束，S3）。**保守写法：`!=='completed' && !=='failed'` 一律视为进行中**。超 20 分钟无进展会带 `stall_state`=`queued`（队列积压）/`stalled`（疑似卡死）；`GET /knowledge/:id/stages`、`/spans` 可看 `current_stage`、`last_error`（S3）。`summary_status` 是另一套状态，与解析无关。

## 7. 检索：`POST /api/v1/knowledge-search`（非流式，首选）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `query` | string | **必填**（`binding:"required"`） |
| `knowledge_base_ids` | []string | 多库检索；兼容旧字段 `knowledge_base_id`（单库） |
| `knowledge_ids` | []string | 限定文档，与 KB 取**并集**；只搜指定文件时**不要**再传 KB id |
| `tag_ids` | []string | 标签过滤 |
| `match_count` | int | 返回条数，上限 200；省略时用空间配置 `rerank_top_k`（默认 10） |
| `vector_threshold` / `keyword_threshold` | float | 省略时默认 0.15 / 0.3 |
| `disable_keywords_match` / `disable_vector_match` | bool | 都为 true → 400 |
| `rerank` | object | `{enabled,model_id,top_k,threshold}`；`{"enabled":false}` 关闭；`rerank.top_k` 优先于 `match_count` |

> ⚠️ **没有顶层 `top_k`**（那是 `rerank.top_k`），**也没有 `similarity`**（分数是 `score`）。"取前 8 条"传 `match_count: 8`。

响应：`{"success":true,"data":[SearchResult],"meta":{"rerank":{...}}}`（S1/S2）。`SearchResult`：`id`、`content`、`knowledge_id`、`knowledge_title`、`score`、`chunk_type`、`knowledge_base_id`、`metadata`（rerank 后含 `model_score`/`base_score`）、`source_locators`（`page`/`bbox`/`row_start`/`start`/`end`/`quote` 等，S1）；S8 另用到 `chunk_index`、`knowledge_filename`、`match_type`。
空结果看 `meta.rerank.outcome`：`all_below_threshold`（判为不相关）、`no_candidates`（召回为空）、`model_error`/`model_unavailable`（模型故障，已按召回顺序返回）、`disabled`、`no_model`（S1）。
图片/附件默认返回 `resource://<handle>`；要可直接渲染的链接加 `?resource_urls=public`，但**受限 KB 的 key 用 `public` 会 403**（S1）。底层召回替代：`POST /knowledge-bases/:id/hybrid-search`，body 用 `query_text`，默认不 rerank（S3）。

## 8. 问答：`POST /api/v1/knowledge-chat/:session_id`（SSE）

| 字段 | 说明 |
| --- | --- |
| `query` | 用户问题（带内联图片/附件 base64 时才可省） |
| `knowledge_base_ids` / `knowledge_ids` | 检索范围 |
| `web_search_enabled` | 联网搜索；**仅当智能体本身开启联网才生效**，纯知识问答下基本无效 |
| `summary_model_id` | 总结模型 id（**没有名为 `summary` 的布尔字段**，见 §11） |
| `reasoning_effort` | `off`/`auto`/`minimal`/`low`/`medium`/`high`/`xhigh`/`max` |
| `disable_title` / `channel` | 禁用自动标题 / 来源渠道，建议 `"api"`（S8） |
| `agent_enabled` / `agent_id` | 走 Agent(ReAct) 链路，否则走 RAG 快速问答 |
| `images` / `attachment_uploads` / `attachment_ids` | 图片与附件 |

事件序列（RAG）：`references` → `answer`* → `complete`；Agent 链路另有 `thinking`/`tool_call`/`tool_result` 等（S1/S2）。同会话已有 Agent 回答在生成时再调 `agent-chat` → 409（S2）。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST/GET | `/sessions` | 建会话 `{"title":"..."}` → 201 `data.id`；列表参数 `page`/`page_size`/`keyword`/`kind`/`source`/`agent_id` |
| GET/PUT/DELETE | `/sessions/:id` | 详情/改名置顶/删除 |
| GET | `/messages/:session_id/load` | `limit`(默认 20)、`before_time`(RFC3339) → `data:[Message]` |
| GET/POST | `/sessions/:id/messages/:message_id/suggestions` | 追问建议（可选） |

```bash
curl -s -X POST $BASE/knowledge-search -H "X-API-Key: $API_KEY" -H 'Content-Type: application/json' -d '{"query":"验收标准","knowledge_base_ids":["kb-1"],"match_count":8}'
curl -N -X POST $BASE/knowledge-chat/s-1 -H "X-API-Key: $API_KEY" -H 'Content-Type: application/json' -d '{"query":"验收标准是什么?","knowledge_base_ids":["kb-1"],"channel":"api"}'
```

## 9. TypeScript 客户端骨架（两条链路均可跑通）

```ts
// weknora.ts — 浏览器/Node18+ 通用；baseUrl 必须已含 /api/v1
export interface SearchResult { id: string; content: string; score?: number; chunk_type?: string; knowledge_id?: string; knowledge_title?: string; knowledge_base_id?: string; metadata?: Record<string, unknown> }
export interface StreamEvent { response_type: string; content?: string; done?: boolean; knowledge_references?: SearchResult[]; session_id?: string; assistant_message_id?: string }
export interface WeknoraOptions { baseUrl: string; apiKey: string; tenantId?: string; timeoutMs?: number }
export class WeknoraClient {
  private readonly base: string
  constructor(private readonly o: WeknoraOptions) { this.base = o.baseUrl.replace(/\/+$/, '') }
  private headers(extra: Record<string, string> = {}): Record<string, string> {
    const h: Record<string, string> = { 'Content-Type': 'application/json', 'X-API-Key': this.o.apiKey, ...extra }
    if (this.o.tenantId) h['X-Tenant-ID'] = this.o.tenantId
    return h
  }
  private async json<T>(method: 'GET' | 'POST' | 'DELETE', path: string, body?: unknown): Promise<T> {
    const res = await fetch(this.base + path, { method, headers: this.headers(), body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(this.o.timeoutMs ?? 30_000) })
    const text = await res.text()
    if (!res.ok) throw new Error(`${method} ${path} -> HTTP ${res.status}: ${text.slice(0, 300)}`)
    return (JSON.parse(text).data ?? null) as T                 // 统一包：数据在 data
  }
  listKnowledgeBases() { return this.json<{ id: string; name: string }[]>('GET', '/knowledge-bases') }
  createSession(title = 'PM 问答') { return this.json<{ id: string }>('POST', '/sessions', { title }).then(s => s.id) }
  /** 链路一：检索（非流式） */
  search(query: string, knowledgeBaseIds: string[], matchCount = 8) {
    return this.json<SearchResult[]>('POST', '/knowledge-search', { query, knowledge_base_ids: knowledgeBaseIds, match_count: matchCount })
  }
  /** 链路二：流式问答；只解析 data: 行，以 complete 为唯一完成标志 */
  async chat(sessionId: string, query: string, knowledgeBaseIds: string[], onEvent?: (e: StreamEvent) => void) {
    const res = await fetch(`${this.base}/knowledge-chat/${encodeURIComponent(sessionId)}`, {
      method: 'POST', headers: this.headers({ Accept: 'text/event-stream' }),
      body: JSON.stringify({ query, knowledge_base_ids: knowledgeBaseIds, channel: 'api' }),
      signal: AbortSignal.timeout(300_000),
    })
    if (!res.ok || !res.body) throw new Error(`knowledge-chat -> HTTP ${res.status}`)
    const reader = res.body.getReader(), dec = new TextDecoder()
    let buf = '', answer = '', done = false, references: SearchResult[] = []
    try {
      while (!done) {
        const { value, done: eof } = await reader.read()
        if (eof) break
        buf += dec.decode(value, { stream: true })
        for (let nl = buf.indexOf('\n'); nl >= 0; nl = buf.indexOf('\n')) {
          const line = buf.slice(0, nl).replace(/\r$/, ''); buf = buf.slice(nl + 1)
          if (!line.startsWith('data:')) continue                  // 跳过 event:/id:/空行
          const payload = line.slice(5).trim()
          if (payload === '' || payload === '[DONE]') continue     // [DONE] 仅容错跳过
          let ev: StreamEvent
          try { ev = JSON.parse(payload) } catch { continue }
          onEvent?.(ev)
          if (ev.response_type === 'answer') answer += ev.content ?? ''
          else if (ev.response_type === 'references' && ev.knowledge_references) references = ev.knowledge_references
          else if (ev.response_type === 'error') throw new Error(`流内 error 事件: ${ev.content}`)
          else if (ev.response_type === 'complete') { done = true; break }
        }
      }
    } finally { await reader.cancel().catch(() => undefined) }
    if (!done) throw new Error(`流在 complete 前中断，仅收到 ${answer.length} 字`)
    return { answer, references }
  }
}
// 用法：const c = new WeknoraClient({ baseUrl: 'http://127.0.0.1:8080/api/v1', apiKey: KEY })
// console.log(await c.search('验收标准', ['kb-1']))
// await c.chat(await c.createSession(), '验收标准是什么？', ['kb-1'], e => { if (e.response_type === 'answer') process.stdout.write(e.content ?? '') })
```

## 10. 部署与联调提示

1. **起服务**（S7）：`cp .env.example .env`，填 `DB_USER/DB_PASSWORD/DB_NAME`、`REDIS_PASSWORD`、`JWT_SECRET`（`openssl rand -hex 32`）、`SYSTEM_AES_KEY`（**必须 32 字节**，`openssl rand -hex 16`；升级时不可更换，否则已加密凭据无法解密）→ `docker compose up -d`；`http://localhost` 进注册页。
2. **拿 API Key**：① Web UI「设置 → API Key」（仅 Owner）；② `POST /auth/login` → `POST /tenants/:id/api-keys`（Owner、仅 JWT），响应 `data.api_key`/`data.token` 明文**只返回一次**（S4）；列表接口只给掩码。
3. **CORS 与是否需要后端代理**（S6，`internal/router/router.go`）：`AllowOrigins:["*"]`，`AllowHeaders` 含 `Authorization`、`X-API-Key`、`X-Tenant-ID`、`X-Request-ID`，`AllowCredentials:true`。认证全走显式 header、不依赖 cookie，浏览器**能**直接跨域；但 `*` 与 credentials 组合对带凭据请求无效，且把 Key 放进浏览器等于公开密钥 → **PM 必须由后端代理**：前端只调同源 `/api/**`，服务端注入 `X-API-Key`，顺带解决 SSE 缓冲与密钥轮换。
4. **SSE 穿透与体积限制**：反代必须关缓冲（nginx `proxy_buffering off;`），`proxy_read_timeout` ≥ 生成时长，否则 `answer` 会攒到最后一次性到达。上传上限 `MAX_FILE_SIZE_MB`（Helm `global.maxFileSizeMB`）默认 50，同时作用于前端 nginx、app、docreader（S7）。
5. **离线/私有化**：检索默认 ParadeDB(PG17 + BM25/向量)，解析靠 docreader(gRPC 50051)，对话/向量/重排需自备模型——本地 Ollama（`http://host.docker.internal:11434`，`OLLAMA_OPTIONAL=true` 时不可用仅告警）或任意 OpenAI 兼容 API（S7）。无外网时 URL 导入失败；`resource_urls=public` 依赖存储预签名或 `APP_EXTERNAL_URL`，都无则回落 `resource://` + `/files` 鉴权代理（S1）。
6. **排障**：每请求带 `X-Request-ID` 贯穿 app 与 docreader 日志（S7）；先 `GET /health` 再 `GET /knowledge-bases` 逐层验证网络→认证→权限。错误自查顺序：401 key 无效 → 403 缺 `retrieve`/`ingest`/`chat` 或 KB 不在白名单 → 409 `TENANT_REQUIRED`（平台 key 漏 `X-Tenant-ID`）→ 429 配额。

## 11. 未证实项与保守写法

| 事项 | 状态 | 最保守写法 |
| --- | --- | --- |
| `[DONE]` 终止符 | 文档未声明；官方 TS 客户端仅忽略 | 以 `response_type==="complete"` 为准 |
| `similarity` 相似度字段 | 未证实 | 用 `score`，缺失按 0 |
| 顶层 `top_k` | 未证实（只有 `match_count`、`rerank.top_k`） | 传 `match_count` |
| `summary` 布尔参数 | 未证实 | 只传 `summary_model_id` |
| `Knowledge` / `SearchResult` 全量字段 | 文档只列部分（Knowledge 确认 `parse_status`/`file_name`/`folder_path`/`title`/`description`/`custom_metadata`） | 未知字段可选并忽略，只依赖 `content`/`score`/`knowledge_id`/`knowledge_title` |
| 成功包里的 `message` | 仅删除类接口返回 | 不解析，只看 `success`/HTTP 状态 |

## 12. 来源清单

| 编号 | URL |
| --- | --- |
| S1 总览（认证/响应/错误码/SSE/检索选型）· S2 会话与聊天 | https://raw.githubusercontent.com/Tencent/WeKnora/main/website-docs/04-api/01-api-overview.md · https://raw.githubusercontent.com/Tencent/WeKnora/main/website-docs/04-api/02-api-chat.md |
| S3 知识库与知识（上传/URL 导入/解析状态）· S4 租户与 API Key | https://raw.githubusercontent.com/Tencent/WeKnora/main/website-docs/04-api/02-api-knowledge.md · https://raw.githubusercontent.com/Tencent/WeKnora/main/website-docs/04-api/02-api-tenant.md |
| S5 认证（login/refresh）· S6 路由与 CORS 源码 | https://raw.githubusercontent.com/Tencent/WeKnora/main/website-docs/04-api/02-api-auth.md · https://raw.githubusercontent.com/Tencent/WeKnora/main/internal/router/router.go |
| S7 安装部署（端口/compose/离线）· S8 官方 TS 客户端（SSE 解析） | https://raw.githubusercontent.com/Tencent/WeKnora/main/website-docs/01-getting-started/02-installation.md · https://raw.githubusercontent.com/Tencent/WeKnora/main/packages/dsh-weknora/src/client.ts |
| 目录索引 | https://api.github.com/repos/Tencent/WeKnora/contents/website-docs/04-api |

---

## 13. 实测校正（2026-11，对接 WeKnora v0.9.x 线上实例）

以下结论来自对真实部署实例（`http://<host>:81/api/v1`）的抓包与调用，**与文档描述有出入的以本节为准**。

### 13.1 站点根 `/health` 不能用来探活

`GET /health` 返回 **HTTP 200 + 前端 index.html**（新版 WeKnora 的根路径由 Web UI 接管），
只看状态码会误判为"已连接"，按 JSON 解析则永远失败。

正确做法：用**带鉴权**的 `GET /api/v1/knowledge-bases` 探活，一次请求同时验证网络、Key 与路径：

| 返回 | 含义 |
| --- | --- |
| 200 + `{"success":true,"data":[...]}` | 正常，`data.length` 即可见知识库数 |
| 401 `{"error":"Unauthorized: missing authentication"}` | 没带 Key / Key 无效 |
| 403 | Key 有效但能力不足（缺 retrieve / ingest / chat） |
| 404 | baseUrl 少了 `/api/v1` |

### 13.2 响应包字段顺序不固定

`{"data":..., "success":true}` 与 `{"success":true,"data":...}` 都出现过，解析必须按字段名取，不能依赖顺序。
列表接口另外可能带 `meta`（如检索的 `meta.rerank`）。

### 13.3 流式问答（`POST /knowledge-chat/{session_id}`）真实帧序列

帧格式为 `event:message` + 单行 `data:{...}`（冒号后无空格），`data` 里靠 `response_type` 区分：

```
agent_query → tool_call(query_understand) → tool_result → tool_call(knowledge_search)
→ tool_result → references → thinking… → answer… → complete
```

- 只有 `answer` 的 `content` 是增量正文，需要拼接；
- `references` 帧的知识库引用在**顶层 `knowledge_references`**（`data.references` 里也有一份）；
- `complete` 是唯一正常结束标记，`done:true` 在 `agent_query` 帧也会出现，**不能用 done 判结束**；
- `thinking` / `tool_call` / `tool_result` 不建议直接透传给终端用户。

### 13.4 其它实测值

- `POST /sessions` 返回 **201**，会话 id 在 `data.id`；
- `POST /knowledge-search` 用 `match_count` 控制条数，命中项含 `content` / `score` / `knowledge_id` / `knowledge_title` / `id`（chunk id）；
- `GET /knowledge-bases/{id}/knowledge?page=1&page_size=100` 返回 `{"data":[...]}`，文档状态字段为 `parse_status`（`completed` 表示可检索）；
- 知识库对象里 `knowledge_count` 才是文档数（不是 `document_count`）。

### 13.5 回答被截断

若 `answer` 帧出现 `Sorry, this answer hit the model's per-response output limit…`，
说明 WeKnora 侧模型的 `max_tokens` 太小，与本系统无关，去 WeKnora 的模型配置调大即可。
