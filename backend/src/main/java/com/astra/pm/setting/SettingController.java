package com.astra.pm.setting;

import com.astra.pm.ai.LlmClient;
import com.astra.pm.common.ApiException;
import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.kb.WeKnoraClient;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.MembershipService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 契约第 8 节：设置。读取对登录用户开放，写操作要求 systemAdmin 或工作区 OWNER/ADMIN。
 * API Key 只写不读（读出永远走 {@link SettingService#publicView()} 的掩码）。
 */
@Slf4j
@Tag(name = "系统设置")
@RestController
@RequestMapping("/settings")
@RequiredArgsConstructor
public class SettingController {

    private final SettingService settingService;
    private final WeKnoraClient weKnoraClient;
    private final LlmClient llmClient;
    private final MembershipService membershipService;
    private final UserRepository userRepository;

    // ------------------------------------------------------------------ 请求/响应 DTO

    public record LlmSettingsReq(@NotBlank(message = "baseUrl 不能为空") String baseUrl,
                                 String apiKey,
                                 @NotBlank(message = "model 不能为空") String model,
                                 Double temperature) {
    }

    public record WeknoraSettingsReq(@NotBlank(message = "baseUrl 不能为空") String baseUrl,
                                     String apiKey,
                                     String apiKeyHeader) {
    }

    public record WebhookSettingsReq(String url, Boolean enabled, String secret) {
    }

    public record LlmTestRes(boolean ok, String message, long latencyMs, String model) {
    }

    public record WeknoraTestRes(boolean ok, String message, long latencyMs) {
    }

    // ------------------------------------------------------------------ 读取

    @GetMapping
    public ApiResponse<Map<String, Object>> get() {
        return ApiResponse.ok(settingService.publicView());
    }

    // ------------------------------------------------------------------ 写入

    @PutMapping("/llm")
    public ApiResponse<Map<String, Object>> updateLlm(
            @RequestHeader(value = "X-Workspace-Id", required = false) Long workspaceId,
            @Valid @RequestBody LlmSettingsReq req) {
        requireWriter(workspaceId);
        settingService.put(SettingService.LLM_BASE_URL, req.baseUrl().trim());
        settingService.put(SettingService.LLM_MODEL, req.model().trim());
        if (req.temperature() != null) {
            settingService.put(SettingService.LLM_TEMPERATURE, String.valueOf(req.temperature()));
        }
        if (hasText(req.apiKey())) {
            settingService.put(SettingService.LLM_API_KEY, req.apiKey().trim());
        }
        return ApiResponse.ok(settingService.publicView());
    }

    @PutMapping("/weknora")
    public ApiResponse<Map<String, Object>> updateWeknora(
            @RequestHeader(value = "X-Workspace-Id", required = false) Long workspaceId,
            @Valid @RequestBody WeknoraSettingsReq req) {
        requireWriter(workspaceId);
        settingService.put(SettingService.WEKNORA_BASE_URL, req.baseUrl().trim());
        if (hasText(req.apiKeyHeader())) {
            settingService.put(SettingService.WEKNORA_API_KEY_HEADER, req.apiKeyHeader().trim());
        }
        if (hasText(req.apiKey())) {
            settingService.put(SettingService.WEKNORA_API_KEY, req.apiKey().trim());
        }
        return ApiResponse.ok(settingService.publicView());
    }

    @PutMapping("/webhook")
    public ApiResponse<Map<String, Object>> updateWebhook(
            @RequestHeader(value = "X-Workspace-Id", required = false) Long workspaceId,
            @RequestBody WebhookSettingsReq req) {
        requireWriter(workspaceId);
        if (req.url() != null) {
            settingService.put(SettingService.WEBHOOK_URL, req.url().trim());
        }
        if (req.enabled() != null) {
            settingService.put(SettingService.WEBHOOK_ENABLED, String.valueOf(req.enabled()));
        }
        if (hasText(req.secret())) {
            settingService.put(SettingService.WEBHOOK_SECRET, req.secret().trim());
        }
        return ApiResponse.ok(settingService.publicView());
    }

    // ------------------------------------------------------------------ 连通性自检

    @PostMapping("/llm/test")
    public ApiResponse<LlmTestRes> testLlm(
            @RequestHeader(value = "X-Workspace-Id", required = false) Long workspaceId) {
        requireWriter(workspaceId);
        return ApiResponse.ok(llmTest());
    }

    @PostMapping("/weknora/test")
    public ApiResponse<WeknoraTestRes> testWeknora(
            @RequestHeader(value = "X-Workspace-Id", required = false) Long workspaceId) {
        requireWriter(workspaceId);
        WeKnoraClient.Health health = weKnoraClient.health();
        return ApiResponse.ok(new WeknoraTestRes(health.ok(), health.message(), health.latencyMs()));
    }

    // ------------------------------------------------------------------ 权限

    private void requireWriter(Long workspaceId) {
        Long userId = AuthContext.userId();
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        if (user.isSystemAdmin()) {
            return;
        }
        if (workspaceId != null) {
            membershipService.requireManager(workspaceId, userId);
            return;
        }
        throw new ApiException(40300, "需要系统管理员或工作区所有者/管理员权限", HttpStatus.FORBIDDEN);
    }

    // ------------------------------------------------------------------ LLM 探测

    private LlmTestRes llmTest() {
        String baseUrl = settingService.get(SettingService.LLM_BASE_URL);
        String model = settingService.get(SettingService.LLM_MODEL);
        if (!hasText(baseUrl)) {
            return new LlmTestRes(false, "未配置 LLM baseUrl", 0L, model);
        }
        // LlmClient.ping() 内部会先试 /v1/models（便宜且能列出模型），拿不到再退回极短对话
        try {
            LlmClient.PingResult result = llmClient.ping();
            return new LlmTestRes(result.ok(), result.message(), result.latencyMs(), result.model());
        } catch (RuntimeException e) {
            return new LlmTestRes(false, "LLM 连接失败：" + e.getMessage(), 0L, model);
        }
    }

    // ------------------------------------------------------------------ 杂项

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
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
