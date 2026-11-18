package com.astra.pm.ai;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** POST /ai/chat 请求体 */
public record AiChatRequest(Long conversationId, Long projectId,
                            @NotBlank(message = "消息不能为空") String message,
                            List<String> kbIds) {
}
