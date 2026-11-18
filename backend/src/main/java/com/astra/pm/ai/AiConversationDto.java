package com.astra.pm.ai;

import java.time.Instant;

public record AiConversationDto(Long id, String title, Long projectId, Instant updatedAt) {

    public static AiConversationDto of(AiConversation c) {
        return new AiConversationDto(c.getId(), c.getTitle(), c.getProjectId(), c.getUpdatedAt());
    }

    /** POST /ai/conversations 请求体，两个字段都可省略 */
    public record CreateRequest(String title, Long projectId) {
    }
}
