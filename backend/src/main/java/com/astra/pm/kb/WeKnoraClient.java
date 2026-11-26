package com.astra.pm.kb;

import com.astra.pm.common.ApiException;
import com.astra.pm.setting.SettingService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * WeKnora HTTP 客户端（JDK HttpClient，无新增依赖）。
 *
 * <p>取证口径见 docs/weknora-api-spec.md：
 * <ul>
 *   <li>业务接口全部挂在 {@code /api/v1} 下；baseUrl 可以自带也可以不带前缀，这里自动补齐。</li>
 *   <li>鉴权走配置化请求头（默认 {@code X-API-Key}），Key 只在服务端出现。</li>
 *   <li>响应统一包 {@code {"success":true,"data":...}}；判定顺序 HTTP 状态码 → success → error.message。</li>
 *   <li>健康检查 {@code GET /health} 在站点根、不在 /api/v1 下，且免认证。</li>
 *   <li>SSE 只认 {@code response_type=complete} 作为结束标记；{@code [DONE]} 仅容错跳过。</li>
 * </ul>
 */
@Slf4j
@Component
public class WeKnoraClient {

    private static final String DEFAULT_API_PREFIX = "/api/v1";
    private static final String DEFAULT_KEY_HEADER = "X-API-Key";
    private static final int MAX_MATCH_COUNT = 200;

    private final SettingService settingService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Duration timeout;
    private final String apiPrefix;

    public WeKnoraClient(SettingService settingService,
                         ObjectMapper objectMapper,
                         @Value("${astra.weknora.api-prefix:/api/v1}") String apiPrefix,
                         @Value("${astra.weknora.timeout-seconds:60}") long timeoutSeconds) {
        this.settingService = settingService;
        this.objectMapper = objectMapper;
        this.apiPrefix = normalizePrefix(apiPrefix);
        this.timeout = Duration.ofSeconds(timeoutSeconds > 0 ? timeoutSeconds : 60L);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    // ------------------------------------------------------------------ 返回模型

    /** 健康检查结果。{@code baseUrl} 是配置里的基地址（用于前端展示“未连接”时定位）。 */
    public record Health(boolean ok, String message, String baseUrl, long latencyMs) {
    }

    /** 归一化后的 SSE 事件：answer=增量文本；references=引用；complete=正常结束。 */
    public record SseEvent(String responseType,
                           String delta,
                           boolean referencesEvent,
                           List<KbDtos.SearchHit> references,
                           JsonNode raw) {
    }

    // ------------------------------------------------------------------ 统一请求

    /**
     * 统一请求：返回统一响应包里的 {@code data} 节点。
     * 先判 HTTP 状态，再判 {@code success}，失败一律 {@link ApiException#upstream}（HTTP 502）。
     */
    public JsonNode request(String method, String path, Object body) {
        byte[] payload = body == null ? null : toJsonBytes(body);
        Exchange exchange = send(method, apiBase() + path, payload, body == null ? null : "application/json");
        return unwrap(exchange);
    }

    // ------------------------------------------------------------------ 健康检查

    /**
     * 连通性检查。
     *
     * <p>不能用站点根 {@code /health}：新版 WeKnora 的根路径由前端接管，返回的是 index.html，
     * 看起来 200 其实是 SPA 页面（线上实测）。这里改成带鉴权地拉一次知识库列表，
     * 既能验网络，也能验 Key 与路径，报错还能区分 401 / 403 / 404。</p>
     */
    public Health health() {
        String baseUrl;
        try {
            baseUrl = configuredBase();
        } catch (ApiException e) {
            return new Health(false, e.getMessage(), "", 0L);
        }
        String apiKey = settingService.get(SettingService.WEKNORA_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            return new Health(false, "未配置 WeKnora API Key：请在「设置 → 知识库」填写", baseUrl, 0L);
        }
        long start = System.nanoTime();
        try {
            Exchange exchange = send("GET", apiBase() + "/knowledge-bases", null, null);
            long ms = elapsedMs(start);
            int status = exchange.status();
            JsonNode root = exchange.root();
            if (status == 401) {
                return new Health(false, "API Key 未通过认证（401）：确认 Key 未过期、且属于该 WeKnora 空间",
                        baseUrl, ms);
            }
            if (status == 403) {
                return new Health(false, "API Key 权限不足（403）：需要 retrieve / ingest / chat 能力",
                        baseUrl, ms);
            }
            if (status == 404) {
                return new Health(false, "接口不存在（404）：baseUrl 需要包含 " + apiPrefix
                        + "，例如 http://host:81" + apiPrefix, baseUrl, ms);
            }
            if (status / 100 != 2) {
                return new Health(false, "WeKnora 返回 HTTP " + status + "：" + errorMessage(root, "未知错误"),
                        baseUrl, ms);
            }
            if (root != null && root.has("success") && !root.path("success").asBoolean(true)) {
                return new Health(false, "WeKnora 返回失败：" + errorMessage(root, "未知错误"), baseUrl, ms);
            }
            int count = toKbInfos(root == null ? null : root.get("data")).size();
            return new Health(true, "已连接 WeKnora · 可见 " + count + " 个知识库", baseUrl, ms);
        } catch (ApiException e) {
            String message = e.getMessage() == null ? "连接失败" : e.getMessage();
            if (message.contains("无法连接") || message.contains("ConnectException")
                    || message.contains("timed out") || message.contains("timed out")) {
                if (baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost")) {
                    message += "（如果 PM 跑在 Docker 里，127.0.0.1 指的是容器自己，"
                            + "请改成宿主机内网 IP 或 host.docker.internal）";
                } else {
                    message += "（确认端口可访问、安全组与防火墙已放行）";
                }
            }
            return new Health(false, message, baseUrl, elapsedMs(start));
        }
    }

    // ------------------------------------------------------------------ 知识库

    public List<KbDtos.KbInfo> listKnowledgeBases() {
        return toKbInfos(request("GET", "/knowledge-bases", null));
    }

    public KbDtos.KbInfo createKnowledgeBase(String name, String description) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name == null ? "" : name.trim());
        body.put("type", "document");
        if (description != null && !description.isBlank()) {
            body.put("description", description.trim());
        }
        KbDtos.KbInfo info = toKbInfo(request("POST", "/knowledge-bases", body));
        if (info.id() == null || info.id().isBlank()) {
            throw ApiException.upstream("WeKnora: 创建知识库未返回 id");
        }
        return info;
    }

    public List<KbDtos.KbDocument> listKnowledge(String kbId) {
        JsonNode data = request("GET", "/knowledge-bases/" + segment(kbId) + "/knowledge?page=1&page_size=100", null);
        List<KbDtos.KbDocument> documents = new ArrayList<>();
        for (JsonNode node : nodes(data)) {
            documents.add(toDocument(node));
        }
        return documents;
    }

    /**
     * 上传文件：multipart，字段名 {@code file}，另带 {@code fileName}（WeKnora 用它的路径做目录归类）
     * 与可选 {@code metadata}（JSON 字符串）。
     */
    public KbDtos.KbDocument uploadFile(String kbId, MultipartFile file, String metadataJson) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("上传文件为空");
        }
        String original = file.getOriginalFilename() == null ? "upload.bin" : file.getOriginalFilename();
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("读取上传文件失败：" + e.getMessage());
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("fileName", original);
        if (metadataJson != null && !metadataJson.isBlank()) {
            fields.put("metadata", metadataJson);
        }
        MultipartBody multipart = buildMultipart("file", asciiName(original), bytes, file.getContentType(), fields);
        Exchange exchange = send("POST", apiBase() + "/knowledge-bases/" + segment(kbId) + "/knowledge/file",
                multipart.bytes(), multipart.contentType());

        // 重复上传：WeKnora 回 409，但 data 里带已存在的 Knowledge，可直接复用其 id（spec §3）
        if (exchange.status() == 409 && exchange.root() != null) {
            JsonNode existing = exchange.root().get("data");
            if (existing != null && existing.isObject() && existing.hasNonNull("id")) {
                return toDocument(existing);
            }
        }
        return toDocument(unwrap(exchange));
    }

    /**
     * 删除文档。WeKnora 的删除是异步的（返回 data.task_id），这里只保证请求被受理。
     * {@code kbId} 仅为与控制器签名一致/日志定位保留，实际路径是 {@code DELETE /knowledge/:id}。
     */
    public void deleteKnowledge(String kbId, String knowledgeId) {
        if (log.isDebugEnabled()) {
            log.debug("WeKnora 删除文档 kb={} knowledge={}", kbId, knowledgeId);
        }
        request("DELETE", "/knowledge/" + segment(knowledgeId), null);
    }

    // ------------------------------------------------------------------ 检索

    public List<KbDtos.SearchHit> search(String query, List<String> kbIds, Integer matchCount) {
        if (query == null || query.isBlank()) {
            throw ApiException.badRequest("查询词不能为空");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query.trim());
        if (kbIds != null && !kbIds.isEmpty()) {
            body.put("knowledge_base_ids", kbIds);
        }
        // 注意：没有顶层 top_k，只有 match_count（rerank.top_k 优先，但这里不用 rerank）
        int size = matchCount == null || matchCount <= 0 ? 8 : Math.min(matchCount, MAX_MATCH_COUNT);
        body.put("match_count", size);

        JsonNode data = request("POST", "/knowledge-search", body);
        List<KbDtos.SearchHit> hits = new ArrayList<>();
        for (JsonNode node : nodes(data)) {
            hits.add(toHit(node));
        }
        return hits;
    }

    // ------------------------------------------------------------------ 问答（SSE）

    public String createSession() {
        JsonNode data = request("POST", "/sessions", Map.of("title", "PM 问答"));
        String id = data.path("id").asText("");
        if (id.isBlank()) {
            throw ApiException.upstream("WeKnora: 创建会话未返回 id");
        }
        return id;
    }

    /**
     * 流式问答。只处理 {@code data:} 行（跳过 event:/id:/空行/[DONE]），以 {@code response_type=complete}
     * 作为唯一正常结束条件；{@code error} 事件直接抛 {@link ApiException#upstream}。
     */
    public void chatStream(String sessionId, String query, List<String> kbIds, Consumer<SseEvent> onEvent) {
        if (query == null || query.isBlank()) {
            throw ApiException.badRequest("问题不能为空");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw ApiException.badRequest("缺少会话 id");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query.trim());
        if (kbIds != null && !kbIds.isEmpty()) {
            body.put("knowledge_base_ids", kbIds);
        }
        body.put("channel", "api");

        HttpRequest.Builder builder = newRequest(apiBase() + "/knowledge-chat/" + segment(sessionId));
        builder.header("Accept", "text/event-stream");
        builder.header("Content-Type", "application/json");
        builder.POST(HttpRequest.BodyPublishers.ofByteArray(toJsonBytes(body)));

        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw ApiException.upstream("无法连接 WeKnora：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("WeKnora 对话请求被中断");
        }

        boolean completed = false;
        try (InputStream stream = response.body();
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {

            if (response.statusCode() / 100 != 2) {
                throw ApiException.upstream("WeKnora: "
                        + errorMessage(parse(readAll(reader)), "HTTP " + response.statusCode()));
            }

            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.strip();
                if (trimmed.isEmpty() || trimmed.startsWith(":")) {
                    continue;
                }
                if (trimmed.startsWith("event:")) {
                    continue; // 事件名不参与判定，只认 data 里的 response_type
                }
                if (!trimmed.startsWith("data:")) {
                    continue;
                }
                String payload = trimmed.substring(5).strip();
                if (payload.isEmpty() || "[DONE]".equals(payload)) {
                    continue; // [DONE] 不是协议的一部分，仅容错跳过，绝不能当结束条件
                }
                JsonNode node = parse(payload);
                if (node == null) {
                    continue;
                }
                String type = node.path("response_type").asText("").toLowerCase(Locale.ROOT);
                switch (type) {
                    case "answer" -> {
                        String delta = firstNonBlank(
                                node.path("content").asText(""),
                                node.path("answer").path("content").asText(""));
                        if (!delta.isEmpty()) {
                            onEvent.accept(new SseEvent("answer", delta, false, List.of(), node));
                        }
                    }
                    case "references" -> onEvent.accept(new SseEvent("references", "",
                            true, toHits(node.get("knowledge_references")), node));
                    case "complete" -> completed = true;
                    case "error" -> throw ApiException.upstream("WeKnora: "
                            + firstNonBlank(node.path("content").asText(""),
                            node.path("message").asText(""), "对话失败"));
                    default -> {
                        // thinking / tool_call / tool_result / session_title 等：不往浏览器透传
                    }
                }
                if (completed) {
                    return;
                }
            }
        } catch (IOException e) {
            throw ApiException.upstream("WeKnora 流式读取失败：" + e.getMessage());
        }
        if (!completed) {
            throw ApiException.upstream("WeKnora: 流在 complete 之前中断（已收到部分回答）");
        }
    }

    // ------------------------------------------------------------------ 内部：请求构造/响应处理

    private record Exchange(int status, JsonNode root) {
    }

    private record MultipartBody(byte[] bytes, String contentType) {
    }

    private HttpRequest.Builder newRequest(String url) {
        HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder(URI.create(url)).timeout(timeout);
        } catch (IllegalArgumentException e) {
            throw ApiException.upstream("WeKnora 地址无效：" + e.getMessage());
        }
        String apiKey = settingService.get(SettingService.WEKNORA_API_KEY);
        if (apiKey != null && !apiKey.isBlank()) {
            String header = settingService.get(SettingService.WEKNORA_API_KEY_HEADER);
            builder.header(header == null || header.isBlank() ? DEFAULT_KEY_HEADER : header.trim(), apiKey.trim());
        }
        return builder;
    }

    private Exchange send(String method, String url, byte[] payload, String contentType) {
        HttpRequest.Builder builder = newRequest(url);
        builder.header("Accept", "application/json");
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        builder.method(method, payload == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(payload));
        try {
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Exchange(response.statusCode(), parse(response.body()));
        } catch (IOException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw ApiException.upstream("无法连接 WeKnora：" + detail + "（" + url + "）");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("WeKnora 请求被中断");
        }
    }

    private JsonNode unwrap(Exchange exchange) {
        JsonNode root = exchange.root();
        if (exchange.status() < 200 || exchange.status() >= 300) {
            throw ApiException.upstream("WeKnora: " + errorMessage(root, "HTTP " + exchange.status()));
        }
        if (root != null && root.has("success") && !root.path("success").asBoolean(true)) {
            throw ApiException.upstream("WeKnora: " + errorMessage(root, "请求失败"));
        }
        JsonNode data = root == null ? null : root.get("data");
        return data == null ? NullNode.getInstance() : data;
    }

    private String errorMessage(JsonNode root, String fallback) {
        if (root == null) {
            return fallback;
        }
        JsonNode error = root.get("error");
        if (error != null && error.isObject()) {
            String message = error.path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        }
        if (error != null && error.isTextual() && !error.asText().isBlank()) {
            return error.asText();
        }
        for (String field : List.of("message", "msg", "error_message")) {
            JsonNode node = root.get(field);
            if (node != null && node.isTextual() && !node.asText().isBlank()) {
                return node.asText();
            }
        }
        return fallback;
    }

    // ------------------------------------------------------------------ 内部：地址

    private String configuredBase() {
        String base = settingService.get(SettingService.WEKNORA_BASE_URL);
        if (base == null || base.isBlank()) {
            throw ApiException.upstream("WeKnora 未配置：请在设置中填写 baseUrl（WEKNORA_BASE_URL）");
        }
        return stripTrailingSlash(base.trim());
    }

    private String apiBase() {
        String base = configuredBase();
        return base.toLowerCase(Locale.ROOT).endsWith(apiPrefix.toLowerCase(Locale.ROOT))
                ? base
                : base + apiPrefix;
    }

    private static String stripTrailingSlash(String value) {
        String out = value;
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    private static String normalizePrefix(String raw) {
        String prefix = raw == null || raw.isBlank() ? DEFAULT_API_PREFIX : raw.trim();
        if (!prefix.startsWith("/")) {
            prefix = "/" + prefix;
        }
        while (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix.isEmpty() ? DEFAULT_API_PREFIX : prefix;
    }

    private static String segment(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // ------------------------------------------------------------------ 内部：multipart

    private MultipartBody buildMultipart(String fieldName,
                                         String fileName,
                                         byte[] content,
                                         String contentType,
                                         Map<String, String> fields) {
        String boundary = "----AstraPm" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            for (Map.Entry<String, String> field : fields.entrySet()) {
                if (field.getValue() == null) {
                    continue;
                }
                out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(("Content-Disposition: form-data; name=\"" + field.getKey() + "\"\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(field.getValue().getBytes(StandardCharsets.UTF_8));
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\""
                    + fileName.replace("\"", "") + "\"\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Type: " + (contentType == null || contentType.isBlank()
                    ? "application/octet-stream" : contentType) + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(content);
            out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw ApiException.badRequest("构造上传请求失败：" + e.getMessage());
        }
        return new MultipartBody(out.toByteArray(), "multipart/form-data; boundary=" + boundary);
    }

    /** HTTP header 里的 filename 只放 ASCII（中文名走 fileName 字段，spec §6 的目录归类也走它）。 */
    private static String asciiName(String name) {
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 && name.length() - dot <= 12 ? name.substring(dot) : "";
        String base = extension.isEmpty() ? name : name.substring(0, dot);
        String ascii = base.replaceAll("[^A-Za-z0-9._-]", "");
        if (ascii.isBlank()) {
            ascii = "upload";
        }
        return ascii + extension;
    }

    // ------------------------------------------------------------------ 内部：JSON 映射

    private List<KbDtos.KbInfo> toKbInfos(JsonNode data) {
        List<KbDtos.KbInfo> infos = new ArrayList<>();
        for (JsonNode node : nodes(data)) {
            infos.add(toKbInfo(node));
        }
        return infos;
    }

    private KbDtos.KbInfo toKbInfo(JsonNode node) {
        if (node == null || node.isNull()) {
            return new KbDtos.KbInfo(null, null, null, 0, null);
        }
        return new KbDtos.KbInfo(
                text(node, "id"),
                text(node, "name"),
                text(node, "description"),
                intValue(node, "document_count", "knowledge_count", "doc_count", "num_documents"),
                text(node, "updated_at", "updatedAt"));
    }

    private KbDtos.KbDocument toDocument(JsonNode node) {
        if (node == null || node.isNull()) {
            return new KbDtos.KbDocument(null, null, null, "pending", 0L, null, null);
        }
        String title = text(node, "title", "file_name", "filename", "knowledge_title");
        return new KbDtos.KbDocument(
                text(node, "id", "knowledge_id"),
                title,
                text(node, "file_name", "filename", "title"),
                parseStatus(text(node, "parse_status", "status")),
                longValue(node, "size", "file_size"),
                text(node, "created_at", "createdAt"),
                text(node, "error_message", "last_error"));
    }

    private List<KbDtos.SearchHit> toHits(JsonNode data) {
        List<KbDtos.SearchHit> hits = new ArrayList<>();
        for (JsonNode node : nodes(data)) {
            hits.add(toHit(node));
        }
        return hits;
    }

    private KbDtos.SearchHit toHit(JsonNode node) {
        return new KbDtos.SearchHit(
                text(node, "id", "chunk_id"),
                text(node, "content"),
                doubleValue(node, "score"),
                text(node, "knowledge_id", "document_id"),
                text(node, "knowledge_title", "document_title", "knowledge_filename"));
    }

    /** data 可能是数组，也可能包在 items/list/... 里，统一摊平。 */
    private List<JsonNode> nodes(JsonNode data) {
        List<JsonNode> out = new ArrayList<>();
        if (data == null || data.isNull() || data.isMissingNode()) {
            return out;
        }
        if (data.isArray()) {
            for (JsonNode node : data) {
                if (node != null && !node.isNull()) {
                    out.add(node);
                }
            }
            return out;
        }
        for (String field : List.of("items", "list", "knowledge_bases", "knowledge", "documents", "sessions")) {
            JsonNode inner = data.get(field);
            if (inner != null && inner.isArray()) {
                for (JsonNode node : inner) {
                    if (node != null && !node.isNull()) {
                        out.add(node);
                    }
                }
                return out;
            }
        }
        out.add(data);
        return out;
    }

    private static String text(JsonNode node, String... fields) {
        if (node == null || node.isNull()) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && value.isValueNode() && !value.isNull()) {
                String text = value.asText("");
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        return null;
    }

    private static int intValue(JsonNode node, String... fields) {
        long value = longValue(node, fields);
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) value;
    }

    private static long longValue(JsonNode node, String... fields) {
        if (node == null || node.isNull()) {
            return 0L;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && value.isNumber()) {
                return value.asLong(0L);
            }
            if (value != null && value.isTextual()) {
                try {
                    return Long.parseLong(value.asText("0").trim());
                } catch (NumberFormatException ignored) {
                    // 忽略非法数字
                }
            }
        }
        return 0L;
    }

    private static double doubleValue(JsonNode node, String... fields) {
        if (node == null || node.isNull()) {
            return 0d;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && value.isNumber()) {
                return value.asDouble(0d);
            }
            if (value != null && value.isTextual()) {
                try {
                    return Double.parseDouble(value.asText("0").trim());
                } catch (NumberFormatException ignored) {
                    // 忽略非法数字
                }
            }
        }
        return 0d;
    }

    private static String parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return "pending";
        }
        // 保守口径：completed / failed 之外一律视为进行中（spec §6）
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ 内部：杂项

    private JsonNode parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(text);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private byte[] toJsonBytes(Object body) {
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("请求序列化失败：" + e.getMessage());
        }
    }

    private static String readAll(BufferedReader reader) {
        StringBuilder builder = new StringBuilder();
        try {
            char[] buffer = new char[2048];
            int read;
            while (builder.length() < 8192 && (read = reader.read(buffer)) >= 0) {
                builder.append(buffer, 0, read);
            }
        } catch (IOException ignored) {
            // 错误体读不全不影响主流程
        }
        return builder.toString();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.strip();
        return trimmed.length() <= 200 ? trimmed : trimmed.substring(0, 200) + "…";
    }
}
