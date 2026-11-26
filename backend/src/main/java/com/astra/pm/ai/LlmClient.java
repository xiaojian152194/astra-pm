package com.astra.pm.ai;

import com.astra.pm.common.ApiException;
import com.astra.pm.setting.SettingService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * 任意 OpenAI 兼容端点的薄客户端（DeepSeek / 通义 / 智谱 / Ollama / vLLM）。
 * 配置全部来自 SettingService，改完立即生效；不缓存 client，避免换 key 后失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(120);
    private static final int ERROR_BODY_LIMIT = 500;

    private final SettingService settingService;
    private final ObjectMapper objectMapper;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    // ==== 对外数据结构 ====

    public record ToolCall(String id, String name, String arguments) {
    }

    public record ChatUsage(int promptTokens, int completionTokens) {
        public static final ChatUsage EMPTY = new ChatUsage(0, 0);

        public ChatUsage plus(ChatUsage other) {
            if (other == null) {
                return this;
            }
            return new ChatUsage(promptTokens + other.promptTokens(), completionTokens + other.completionTokens());
        }
    }

    public record ChatResult(String content, List<ToolCall> toolCalls, String finishReason, ChatUsage usage) {
        public boolean hasToolCalls() {
            return toolCalls != null && !toolCalls.isEmpty();
        }
    }

    /** 流式增量：text 为文本增量（可能为空），finishReason 在结束块上有值 */
    public record Chunk(String text, String finishReason) {
    }

    public record ChatMessage(String role, String content, List<ToolCall> toolCalls, String toolCallId) {
        public static ChatMessage system(String content) {
            return new ChatMessage("system", content, null, null);
        }

        public static ChatMessage user(String content) {
            return new ChatMessage("user", content, null, null);
        }

        public static ChatMessage assistant(String content, List<ToolCall> toolCalls) {
            return new ChatMessage("assistant", content, toolCalls, null);
        }

        public static ChatMessage tool(String toolCallId, String content) {
            return new ChatMessage("tool", content, null, toolCallId);
        }
    }

    public record PingResult(boolean ok, String message, long latencyMs, String model) {
    }

    // ==== 配置读取 ====

    public String model() {
        return settingService.get(SettingService.LLM_MODEL);
    }

    public String baseUrl() {
        return settingService.get(SettingService.LLM_BASE_URL);
    }

    public boolean isConfigured() {
        String key = settingService.get(SettingService.LLM_API_KEY);
        String base = baseUrl();
        String m = model();
        return notBlank(key) && notBlank(base) && notBlank(m);
    }

    public double temperature() {
        String raw = settingService.get(SettingService.LLM_TEMPERATURE);
        try {
            double v = Double.parseDouble(raw == null ? "" : raw.trim());
            return Math.max(0d, Math.min(2d, v));
        } catch (NumberFormatException e) {
            return 0.3d;
        }
    }

    /**
     * 端点规范化：兼容几种常见的 baseUrl 写法。
     *
     * <ul>
     *   <li>OpenAI / DeepSeek：{@code https://api.deepseek.com} → {@code .../v1/chat/completions}</li>
     *   <li>Ollama 本地：{@code http://127.0.0.1:11434} → {@code .../v1/chat/completions}</li>
     *   <li>Ollama 原生：{@code https://ollama.com/api} 或 {@code .../api/v1} → 去掉 /api 再补 /v1</li>
     *   <li>已经写全的 {@code .../v1/chat/completions} 原样使用</li>
     * </ul>
     */
    public String completionUrl() {
        String b = normalizedBase();
        if (b.endsWith("/chat/completions")) {
            return b;
        }
        return v1Base(b) + "/chat/completions";
    }

    /** OpenAI 兼容的模型列表端点（Ollama 云同样支持 /v1/models）。 */
    public String modelsUrl() {
        String b = normalizedBase();
        if (b.endsWith("/models")) {
            return b;
        }
        return v1Base(b) + "/models";
    }

    private String normalizedBase() {
        String base = baseUrl();
        if (!notBlank(base)) {
            throw ApiException.upstream("模型未配置：请先在设置页填写 LLM Base URL");
        }
        String b = base.trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        return b;
    }

    /** 把各种写法收敛成 {@code .../v1}。 */
    private String v1Base(String b) {
        // 先剥掉 Ollama 原生前缀：/api/v1、/api 本身以 /v1 结尾，必须先处理，
        // 否则会被当成"已经是 OpenAI 的 /v1"而拼出 /api/v1/models
        if (b.endsWith("/api/v1")) {
            b = b.substring(0, b.length() - "/api/v1".length());
        } else if (b.endsWith("/api")) {
            b = b.substring(0, b.length() - "/api".length());
        }
        if (b.endsWith("/v1")) {
            return b;
        }
        if (b.contains("/v1/")) {
            return b.substring(0, b.indexOf("/v1/") + 3);
        }
        return b + "/v1";
    }

    /**
     * 是否是 Ollama 系（本地 11434、ollama.com 云，或写了 /api 原生前缀）。
     * 用于规避它不支持的请求字段。
     */
    public boolean isOllamaLike() {
        String base;
        try {
            base = normalizedBase().toLowerCase(Locale.ROOT);
        } catch (ApiException e) {
            return false;
        }
        return base.contains("ollama.com")
                || base.contains(":11434")
                || base.endsWith("/api")
                || base.endsWith("/api/v1");
    }

    /** 模型列表：/v1/models 拿不到时，对 Ollama 再试一次原生 /api/tags。 */
    public ModelList listModels() {
        String url;
        try {
            url = modelsUrl();
        } catch (ApiException e) {
            return new ModelList(false, List.of(), e.getMessage());
        }
        HttpResponse<String> response;
        String key = settingService.get(SettingService.LLM_API_KEY);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .header("Accept", "application/json")
                    .GET();
            if (notBlank(key)) {
                builder.header("Authorization", "Bearer " + key.trim());
            }
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new ModelList(false, List.of(), "无法连接模型服务：" + safeMessage(e));
        }
        if (response.statusCode() / 100 != 2) {
            if (isOllamaLike()) {
                ModelList nativeList = listOllamaTags();
                if (nativeList.ok()) {
                    return nativeList;
                }
            }
            return new ModelList(false, List.of(),
                    "获取模型列表失败：HTTP " + response.statusCode() + " " + truncate(response.body(), 160));
        }
        List<String> ids = parseModelIds(response.body());
        if (ids.isEmpty() && isOllamaLike()) {
            ModelList nativeList = listOllamaTags();
            if (nativeList.ok() && !nativeList.models().isEmpty()) {
                return nativeList;
            }
        }
        return new ModelList(true, ids, ids.isEmpty() ? "连接正常，但没有返回模型" : "共 " + ids.size() + " 个模型");
    }

    /** Ollama 原生 /api/tags */
    private ModelList listOllamaTags() {
        String base = normalizedBase();
        if (base.endsWith("/v1")) {
            base = base.substring(0, base.length() - 3);
        }
        if (base.endsWith("/api")) {
            base = base.substring(0, base.length() - 4);
        }
        String url = base + "/api/tags";
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .header("Accept", "application/json")
                    .GET();
            String key = settingService.get(SettingService.LLM_API_KEY);
            if (notBlank(key)) {
                builder.header("Authorization", "Bearer " + key.trim());
            }
            HttpResponse<String> response = http.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                return new ModelList(false, List.of(), "HTTP " + response.statusCode());
            }
            List<String> ids = new ArrayList<>();
            JsonNode root = objectMapper.readTree(response.body());
            for (JsonNode node : root.path("models")) {
                String name = textOf(node.get("name"));
                if (notBlank(name)) {
                    ids.add(name);
                }
            }
            ids = distinctSorted(ids);
            return new ModelList(true, ids, "共 " + ids.size() + " 个模型");
        } catch (Exception e) {
            return new ModelList(false, List.of(), safeMessage(e));
        }
    }

    private List<String> parseModelIds(String body) {
        List<String> ids = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(body);
            for (JsonNode node : root.path("data")) {
                String id = textOf(node.get("id"));
                if (notBlank(id)) {
                    ids.add(id);
                }
            }
            if (ids.isEmpty()) {
                for (JsonNode node : root.path("models")) {
                    String name = textOf(node.get("name"));
                    if (!notBlank(name)) {
                        name = textOf(node.get("model"));
                    }
                    if (notBlank(name)) {
                        ids.add(name);
                    }
                }
            }
        } catch (Exception ignored) {
            // 解析失败按空列表处理
        }
        return distinctSorted(ids);
    }

    private List<String> distinctSorted(List<String> ids) {
        return ids.stream().filter(LlmClient::notBlank).distinct().sorted().toList();
    }

    public record ModelList(boolean ok, List<String> models, String message) {
    }

    // ==== 非流式 ====

    public ChatResult chat(List<ChatMessage> messages, List<AiToolRegistry.ToolDef> tools) {
        HttpRequest request = buildRequest(messages, tools, false, true);
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw ApiException.upstream("模型调用失败: 请求超时（120s）");
        } catch (IOException e) {
            throw ApiException.upstream("模型调用失败: " + safeMessage(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("模型调用失败: 请求被中断");
        }
        if (response.statusCode() != 200) {
            throw ApiException.upstream(errorMessage(response.statusCode(), response.body()));
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(response.body());
        } catch (Exception e) {
            throw ApiException.upstream("模型调用失败: 响应不是合法 JSON");
        }
        JsonNode choice = root.path("choices").path(0);
        JsonNode message = choice.path("message");
        String content = textOf(message.get("content"));
        return new ChatResult(content == null ? "" : content,
                parseToolCalls(message.get("tool_calls")),
                textOf(choice.get("finish_reason")),
                parseUsage(root.get("usage")));
    }

    // ==== 流式 ====

    /**
     * 逐块解析 SSE：choices[0].delta.content 立即回调文本，delta.tool_calls[] 按 index 累积，
     * 结束时返回拼装好的 ChatResult（含工具调用与 usage）。
     */
    public ChatResult streamChat(List<ChatMessage> messages, List<AiToolRegistry.ToolDef> tools,
                                 Consumer<Chunk> onDelta) {
        boolean includeUsage = true;
        while (true) {
            HttpRequest request = buildRequest(messages, tools, true, includeUsage);
            HttpResponse<InputStream> response;
            try {
                response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (HttpTimeoutException e) {
                throw ApiException.upstream("模型调用失败: 请求超时（120s）");
            } catch (IOException e) {
                throw ApiException.upstream("模型调用失败: " + safeMessage(e));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw ApiException.upstream("模型调用失败: 请求被中断");
            }
            if (response.statusCode() != 200) {
                String body = readAll(response.body());
                // 少数兼容端点不认 stream_options，去掉后重试一次（此时尚未输出任何增量，重试不会重复文本）
                if (includeUsage && streamOptionsUnsupported(response.statusCode(), body)) {
                    includeUsage = false;
                    continue;
                }
                throw ApiException.upstream(errorMessage(response.statusCode(), body));
            }
            return readStream(response.body(), onDelta);
        }
    }

    private ChatResult readStream(InputStream in, Consumer<Chunk> onDelta) {
        StringBuilder content = new StringBuilder();
        Map<Integer, ToolCallBuilder> calls = new TreeMap<>();
        ChatUsage usage = ChatUsage.EMPTY;
        String finish = null;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || !trimmed.startsWith("data:")) {
                    continue;
                }
                String payload = trimmed.substring(5).trim();
                if (payload.isEmpty() || "[DONE]".equals(payload)) {
                    continue;
                }
                JsonNode node;
                try {
                    node = objectMapper.readTree(payload);
                } catch (Exception e) {
                    continue;
                }
                JsonNode usageNode = node.get("usage");
                if (usageNode != null && usageNode.isObject()) {
                    ChatUsage u = parseUsage(usageNode);
                    if (u.promptTokens() > 0 || u.completionTokens() > 0) {
                        usage = u;
                    }
                }
                JsonNode choices = node.path("choices");
                if (!choices.isArray() || choices.isEmpty()) {
                    continue;
                }
                JsonNode choice = choices.get(0);
                JsonNode delta = choice.path("delta");
                String text = textOf(delta.get("content"));
                if (text != null && !text.isEmpty()) {
                    content.append(text);
                    if (onDelta != null) {
                        onDelta.accept(new Chunk(text, null));
                    }
                }
                JsonNode toolCalls = delta.get("tool_calls");
                if (toolCalls != null && toolCalls.isArray()) {
                    for (JsonNode item : toolCalls) {
                        accumulateToolCall(calls, item);
                    }
                }
                // 兼容部分服务在最后一块把完整 tool_calls 放进 message 的情况
                JsonNode messageCalls = choice.path("message").path("tool_calls");
                if (messageCalls.isArray()) {
                    for (JsonNode item : messageCalls) {
                        accumulateToolCall(calls, item);
                    }
                }
                String reason = textOf(choice.get("finish_reason"));
                if (reason != null && !reason.isBlank() && !"null".equals(reason)) {
                    finish = reason;
                }
            }
        } catch (IOException e) {
            throw ApiException.upstream("模型调用失败: 读取响应流失败（" + safeMessage(e) + "）");
        }
        List<ToolCall> toolCalls = new ArrayList<>();
        for (ToolCallBuilder b : calls.values()) {
            if (notBlank(b.name)) {
                toolCalls.add(new ToolCall(notBlank(b.id) ? b.id : "call_" + b.index,
                        b.name, b.arguments.length() == 0 ? "{}" : b.arguments.toString()));
            }
        }
        return new ChatResult(content.toString(), toolCalls, finish, usage);
    }

    private static final class ToolCallBuilder {
        private int index;
        private String id;
        private String name;
        private final StringBuilder arguments = new StringBuilder();
    }

    private void accumulateToolCall(Map<Integer, ToolCallBuilder> calls, JsonNode item) {
        int index = item.path("index").asInt(calls.size());
        ToolCallBuilder builder = calls.computeIfAbsent(index, k -> {
            ToolCallBuilder b = new ToolCallBuilder();
            b.index = k;
            return b;
        });
        String id = textOf(item.get("id"));
        if (notBlank(id) && !notBlank(builder.id)) {
            builder.id = id;
        }
        JsonNode fn = item.path("function");
        String name = textOf(fn.get("name"));
        if (notBlank(name) && !notBlank(builder.name)) {
            builder.name = name;
        }
        String args = textOf(fn.get("arguments"));
        if (args != null) {
            builder.arguments.append(args);
        }
    }

    // ==== 连通性测试 ====

    /**
     * 连通性测试：优先拉一次模型列表（便宜、能顺带告诉用户有哪些模型），
     * 拿不到（比如某些自建网关不实现 /v1/models）再退回一次极短对话。
     */
    public PingResult ping() {
        long start = System.nanoTime();
        String model = null;
        try {
            model = model();
        } catch (Exception ignored) {
            // 未配置也照样往下走，让 listModels 给出明确提示
        }
        ModelList models = listModels();
        long modelMs = (System.nanoTime() - start) / 1_000_000L;
        if (models.ok()) {
            String message = models.models().isEmpty()
                    ? "连接成功"
                    : "连接成功：可见 " + models.models().size() + " 个模型（"
                    + preview(models.models()) + "）";
            return new PingResult(true, message, modelMs, model);
        }
        // 401/403 说明 Key 有问题，没必要再打一次对话
        String low = models.message() == null ? "" : models.message();
        if (low.contains("401") || low.contains("403")) {
            return new PingResult(false, low, modelMs, model);
        }
        long chatStart = System.nanoTime();
        try {
            ChatResult result = chat(List.of(ChatMessage.user("ping")), List.of());
            long ms = (System.nanoTime() - chatStart) / 1_000_000L;
            String sample = result.content() == null ? "" : result.content().trim();
            return new PingResult(true, sample.isEmpty() ? "连接成功" : "连接成功：" + truncate(sample, 80), ms, model);
        } catch (Exception e) {
            long ms = (System.nanoTime() - chatStart) / 1_000_000L;
            return new PingResult(false, safeMessage(e), ms, model);
        }
    }

    private String preview(List<String> models) {
        int limit = Math.min(models.size(), 3);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(models.get(i));
        }
        if (models.size() > limit) {
            sb.append(" 等");
        }
        return sb.toString();
    }

    // ==== 内部实现 ====

    private HttpRequest buildRequest(List<ChatMessage> messages, List<AiToolRegistry.ToolDef> tools,
                                     boolean stream, boolean includeUsage) {
        String key = settingService.get(SettingService.LLM_API_KEY);
        if (!notBlank(key)) {
            throw ApiException.upstream("模型未配置：请先在设置页填写 LLM API Key");
        }
        String model = model();
        if (!notBlank(model)) {
            throw ApiException.upstream("模型未配置：请先在设置页填写模型名称");
        }

        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", model);
        root.put("temperature", temperature());
        root.put("stream", stream);
        if (stream && includeUsage) {
            root.putObject("stream_options").put("include_usage", true);
        }
        ArrayNode messageArray = root.putArray("messages");
        for (ChatMessage message : messages) {
            writeMessage(messageArray, message);
        }
        if (tools != null && !tools.isEmpty()) {
            ArrayNode toolArray = root.putArray("tools");
            for (AiToolRegistry.ToolDef def : tools) {
                ObjectNode item = toolArray.addObject();
                item.put("type", "function");
                ObjectNode function = item.putObject("function");
                function.put("name", def.name());
                function.put("description", def.description() == null ? "" : def.description());
                if (def.parameters() != null) {
                    function.set("parameters", def.parameters());
                } else {
                    ObjectNode params = function.putObject("parameters");
                    params.put("type", "object");
                    params.putObject("properties");
                }
            }
            // 注意：不发 tool_choice —— OpenAI 缺省即 auto，而 Ollama 的兼容层不支持该字段，
            // 发了反而可能 400。这里省略对两家都安全。
        }

        String json;
        try {
            json = objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw ApiException.upstream("模型调用失败: 请求体序列化失败");
        }
        return HttpRequest.newBuilder(URI.create(completionUrl()))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", stream ? "text/event-stream" : "application/json")
                .header("Authorization", "Bearer " + key.trim())
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
    }

    private void writeMessage(ArrayNode array, ChatMessage message) {
        ObjectNode node = array.addObject();
        node.put("role", message.role());
        if (message.content() != null && !message.content().isEmpty()) {
            node.put("content", message.content());
        } else if ("tool".equals(message.role())) {
            node.put("content", "");
        }
        if ("tool".equals(message.role()) && message.toolCallId() != null) {
            node.put("tool_call_id", message.toolCallId());
        }
        if (message.toolCalls() != null && !message.toolCalls().isEmpty()) {
            ArrayNode toolCalls = node.putArray("tool_calls");
            for (ToolCall call : message.toolCalls()) {
                ObjectNode item = toolCalls.addObject();
                item.put("id", call.id());
                item.put("type", "function");
                ObjectNode function = item.putObject("function");
                function.put("name", call.name());
                function.put("arguments", call.arguments() == null || call.arguments().isBlank() ? "{}" : call.arguments());
            }
        }
    }

    private List<ToolCall> parseToolCalls(JsonNode node) {
        List<ToolCall> calls = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return calls;
        }
        int i = 0;
        for (JsonNode item : node) {
            JsonNode fn = item.path("function");
            String id = textOf(item.get("id"));
            calls.add(new ToolCall(notBlank(id) ? id : "call_" + i,
                    textOf(fn.get("name")),
                    textOf(fn.get("arguments"))));
            i++;
        }
        return calls;
    }

    private ChatUsage parseUsage(JsonNode node) {
        if (node == null || !node.isObject()) {
            return ChatUsage.EMPTY;
        }
        return new ChatUsage(node.path("prompt_tokens").asInt(0), node.path("completion_tokens").asInt(0));
    }

    /** content 可能是字符串，也可能是 [{type:text,text:...}] 形式的数组 */
    private String textOf(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode item : node) {
                String part = textOf(item.get("text"));
                if (part != null) {
                    sb.append(part);
                }
            }
            return sb.toString();
        }
        return null;
    }

    private String errorMessage(int status, String body) {
        return "模型调用失败: " + status + " " + truncate(body, ERROR_BODY_LIMIT);
    }

    private boolean streamOptionsUnsupported(int status, String body) {
        if (status != 400 && status != 422) {
            return false;
        }
        String b = body == null ? "" : body.toLowerCase();
        return b.contains("stream_options") || b.contains("include_usage");
    }

    private String readAll(InputStream in) {
        if (in == null) {
            return "";
        }
        try (InputStream stream = in) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static String truncate(String s, int limit) {
        if (s == null) {
            return "";
        }
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() <= limit ? one : one.substring(0, limit) + "…";
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String safeMessage(Throwable e) {
        String m = e.getMessage();
        return m == null || m.isBlank() ? e.getClass().getSimpleName() : m;
    }
}
