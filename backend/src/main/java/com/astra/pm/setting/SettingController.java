package com.astra.pm.setting;

import com.astra.pm.common.ApiException;
import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.kb.WeKnoraClient;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.MembershipService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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

    /** 用反射探测可选的 AI 模块；LlmClient 不存在时退回裸 HTTP 探测，不硬依赖。 */
    private static final String LLM_CLIENT_CLASS = "com.astra.pm.ai.LlmClient";
    private static final List<String> LLM_PING_METHODS = List.of("ping", "test", "health");

    private final SettingService settingService;
    private final WeKnoraClient weKnoraClient;
    private final MembershipService membershipService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationContext applicationContext;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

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
        String apiKey = settingService.get(SettingService.LLM_API_KEY);
        String model = settingService.get(SettingService.LLM_MODEL);
        if (!hasText(baseUrl)) {
            return new LlmTestRes(false, "未配置 LLM baseUrl", 0L, model);
        }
        Object llmClient = llmClientBean();
        if (llmClient != null) {
            LlmTestRes viaClient = pingLlmClient(llmClient, model);
            if (viaClient != null) {
                return viaClient;
            }
        }
        return rawLlmPing(baseUrl, apiKey, model);
    }

    /**
     * 可选注入：AI 模块的 LlmClient 目前不存在于本仓库，直接引用会在主控统一编译时失败，
     * 因此这里按类名探测，找不到就走裸 HTTP，不硬依赖。
     */
    private Object llmClientBean() {
        try {
            Class<?> type = Class.forName(LLM_CLIENT_CLASS);
            String[] names = applicationContext.getBeanNamesForType(type);
            return names.length == 0 ? null : applicationContext.getBean(names[0]);
        } catch (Exception e) {
            return null;
        }
    }

    private LlmTestRes pingLlmClient(Object bean, String model) {
        for (String name : LLM_PING_METHODS) {
            try {
                Method method = bean.getClass().getMethod(name);
                long start = System.nanoTime();
                Object result = method.invoke(bean);
                long ms = elapsedMs(start);
                if (result instanceof Boolean ok) {
                    return new LlmTestRes(ok, ok ? "LLM 连接正常" : "LLM 连接失败", ms, model);
                }
                if (result instanceof String message) {
                    return new LlmTestRes(true, message.isBlank() ? "LLM 连接正常" : message, ms, model);
                }
                return new LlmTestRes(true, "LLM 连接正常", ms, model);
            } catch (NoSuchMethodException ignored) {
                // 换下一个候选方法名
            } catch (ReflectiveOperationException | RuntimeException e) {
                return new LlmTestRes(false, "LLM 连接失败：" + e.getMessage(), 0L, model);
            }
        }
        return null;
    }

    /** 兜底：按 OpenAI 兼容口径发一次极短的 /chat/completions（max_tokens=1）。 */
    private LlmTestRes rawLlmPing(String baseUrl, String apiKey, String model) {
        String base = baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String url = base.toLowerCase().endsWith("/v1")
                ? base + "/chat/completions"
                : base + "/v1/chat/completions";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", List.of(Map.of("role", "user", "content", "ping")));
        body.put("max_tokens", 1);
        body.put("temperature", 0);
        body.put("stream", false);

        long start = System.nanoTime();
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(objectMapper.writeValueAsBytes(body)));
            if (hasText(apiKey)) {
                builder.header("Authorization", "Bearer " + apiKey.trim());
            }
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long ms = elapsedMs(start);
            if (response.statusCode() / 100 == 2) {
                return new LlmTestRes(true, "LLM 连接正常", ms, model);
            }
            return new LlmTestRes(false,
                    "LLM 返回 HTTP " + response.statusCode() + "：" + abbreviate(response.body()), ms, model);
        } catch (JsonProcessingException e) {
            return new LlmTestRes(false, "LLM 请求序列化失败", 0L, model);
        } catch (IOException e) {
            return new LlmTestRes(false, "无法连接 LLM：" + e.getMessage(), elapsedMs(start), model);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new LlmTestRes(false, "LLM 探测被中断", elapsedMs(start), model);
        } catch (IllegalArgumentException e) {
            return new LlmTestRes(false, "LLM baseUrl 无效：" + e.getMessage(), 0L, model);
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
