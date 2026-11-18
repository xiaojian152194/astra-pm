package com.astra.pm.ai;

/** GET /ai/usage 的响应 */
public record AiUsageSummary(long calls, long promptTokens, long completionTokens, int days) {
}
