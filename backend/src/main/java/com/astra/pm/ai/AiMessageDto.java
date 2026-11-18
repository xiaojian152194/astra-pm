package com.astra.pm.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

/**
 * toolCalls / citations 落库是 JSON 字符串，出参还原成结构化 JSON（数组），前端无需二次 parse。
 */
public record AiMessageDto(Long id, String role, String content, JsonNode toolCalls,
                           JsonNode citations, Instant createdAt) {
}
