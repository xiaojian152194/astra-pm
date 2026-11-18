package com.astra.pm.ai;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一条 SSE 事件（事件名 + 结构化 data）。事件名与字段严格按 docs/api-contract.md §6：
 * delta / tool / citation / usage / done / error。
 * data 由 AiController 用 ObjectMapper 序列化成单行 JSON 再下发，避免手写字符串拼错。
 */
public record SseEvent(String name, Object data) {

    public static SseEvent delta(String text) {
        return new SseEvent("delta", pair("text", text == null ? "" : text));
    }

    public static SseEvent tool(String name, String status, Object args, Object result) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("name", name);
        p.put("status", status);
        if (args != null) {
            p.put("args", args);
        }
        if (result != null) {
            p.put("result", result);
        }
        return new SseEvent("tool", p);
    }

    public static SseEvent citation(Map<String, Object> citation) {
        return new SseEvent("citation", citation == null ? new LinkedHashMap<>() : citation);
    }

    public static SseEvent usage(int promptTokens, int completionTokens) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("promptTokens", promptTokens);
        p.put("completionTokens", completionTokens);
        return new SseEvent("usage", p);
    }

    public static SseEvent done(Long conversationId, Long messageId) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("conversationId", conversationId);
        p.put("messageId", messageId);
        return new SseEvent("done", p);
    }

    public static SseEvent error(String message) {
        return new SseEvent("error", pair("message", message == null || message.isBlank() ? "未知错误" : message));
    }

    private static Map<String, Object> pair(String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(key, value);
        return m;
    }
}
