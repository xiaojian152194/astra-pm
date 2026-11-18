package com.astra.pm.ai;

/**
 * GET /ai/config 的响应。**任何情况下都不包含 apiKey**，只暴露 baseUrl / model。
 */
public record AiConfigResponse(boolean enabled, boolean configured, String model, String baseUrl) {
}
