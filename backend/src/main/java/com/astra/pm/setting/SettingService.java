package com.astra.pm.setting;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运行时可改的配置。DB 优先，yml/env 兜底，保存后立即生效。
 * workspaceId = null 表示全局配置。
 */
@Service
@RequiredArgsConstructor
public class SettingService {

    public static final String LLM_BASE_URL = "llm.base-url";
    public static final String LLM_API_KEY = "llm.api-key";
    public static final String LLM_MODEL = "llm.model";
    public static final String LLM_TEMPERATURE = "llm.temperature";
    public static final String WEKNORA_BASE_URL = "weknora.base-url";
    public static final String WEKNORA_API_KEY = "weknora.api-key";
    public static final String WEKNORA_API_KEY_HEADER = "weknora.api-key-header";
    public static final String WEBHOOK_URL = "webhook.url";
    public static final String WEBHOOK_ENABLED = "webhook.enabled";
    public static final String WEBHOOK_SECRET = "webhook.secret";
    public static final String FEATURE_AI = "feature.ai";
    public static final String FEATURE_KB = "feature.kb";

    private final SettingRepository repository;

    @Value("${astra.llm.base-url}")
    private String llmBaseUrl;

    @Value("${astra.llm.api-key:}")
    private String llmApiKey;

    @Value("${astra.llm.model}")
    private String llmModel;

    @Value("${astra.llm.temperature:0.3}")
    private String llmTemperature;

    @Value("${astra.weknora.base-url}")
    private String weknoraBaseUrl;

    @Value("${astra.weknora.api-key:}")
    private String weknoraApiKey;

    @Value("${astra.weknora.api-key-header:X-API-Key}")
    private String weknoraKeyHeader;

    @Value("${astra.webhook.url:}")
    private String webhookUrl;

    @Value("${astra.webhook.enabled:false}")
    private String webhookEnabled;

    @Value("${astra.webhook.secret:}")
    private String webhookSecret;

    @Transactional(readOnly = true)
    public String get(String key) {
        return repository.findByWorkspaceIdAndSettingKey(null, key)
                .map(AppSetting::getSettingValue)
                .filter(v -> v != null && !v.isBlank())
                .orElseGet(() -> defaultOf(key));
    }

    private String defaultOf(String key) {
        return switch (key) {
            case LLM_BASE_URL -> llmBaseUrl;
            case LLM_API_KEY -> llmApiKey;
            case LLM_MODEL -> llmModel;
            case LLM_TEMPERATURE -> llmTemperature;
            case WEKNORA_BASE_URL -> weknoraBaseUrl;
            case WEKNORA_API_KEY -> weknoraApiKey;
            case WEKNORA_API_KEY_HEADER -> weknoraKeyHeader;
            case WEBHOOK_URL -> webhookUrl;
            case WEBHOOK_ENABLED -> webhookEnabled;
            case WEBHOOK_SECRET -> webhookSecret;
            case FEATURE_AI -> "true";
            case FEATURE_KB -> "true";
            default -> null;
        };
    }

    @Transactional
    public void put(String key, String value) {
        AppSetting s = repository.findByWorkspaceIdAndSettingKey(null, key).orElseGet(() -> {
            AppSetting n = new AppSetting();
            n.setWorkspaceId(null);
            n.setSettingKey(key);
            return n;
        });
        s.setSettingValue(value);
        repository.save(s);
    }

    public boolean bool(String key) {
        return "true".equalsIgnoreCase(get(key));
    }

    public String masked(String key) {
        String v = get(key);
        if (v == null || v.isBlank()) {
            return "";
        }
        if (v.length() <= 8) {
            return "****";
        }
        return v.substring(0, 4) + "****" + v.substring(v.length() - 4);
    }

    /** 供前端展示的配置摘要（不返回明文密钥） */
    @Transactional(readOnly = true)
    public Map<String, Object> publicView() {
        Map<String, Object> llm = new LinkedHashMap<>();
        llm.put("baseUrl", get(LLM_BASE_URL));
        llm.put("model", get(LLM_MODEL));
        llm.put("temperature", get(LLM_TEMPERATURE));
        llm.put("apiKeyMasked", masked(LLM_API_KEY));
        llm.put("configured", !isBlank(get(LLM_API_KEY)));

        Map<String, Object> kb = new LinkedHashMap<>();
        kb.put("baseUrl", get(WEKNORA_BASE_URL));
        kb.put("apiKeyMasked", masked(WEKNORA_API_KEY));
        kb.put("apiKeyHeader", get(WEKNORA_API_KEY_HEADER));
        kb.put("configured", !isBlank(get(WEKNORA_API_KEY)));

        Map<String, Object> webhook = new LinkedHashMap<>();
        webhook.put("url", get(WEBHOOK_URL));
        webhook.put("enabled", bool(WEBHOOK_ENABLED));

        Map<String, Object> features = new LinkedHashMap<>();
        features.put("aiEnabled", bool(FEATURE_AI));
        features.put("kbEnabled", bool(FEATURE_KB));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("llm", llm);
        out.put("weknora", kb);
        out.put("webhook", webhook);
        out.put("features", features);
        return out;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
