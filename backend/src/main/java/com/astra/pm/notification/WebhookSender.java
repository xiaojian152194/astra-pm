package com.astra.pm.notification;

import com.astra.pm.setting.SettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把站内通知同时推到企业微信/飞书/钉钉/通用 Webhook。
 * 失败只记日志，不影响主流程。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookSender {

    private final SettingService settingService;
    private final RestClient.Builder restClientBuilder;

    @Async("astraTaskExecutor")
    public void sendAsync(String type, String title, String body, String link) {
        try {
            if (!settingService.bool(SettingService.WEBHOOK_ENABLED)) {
                return;
            }
            String url = settingService.get(SettingService.WEBHOOK_URL);
            if (url == null || url.isBlank()) {
                return;
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("msgtype", "markdown");
            Map<String, Object> md = new LinkedHashMap<>();
            md.put("content", "**" + title + "**\n" + (body == null ? "" : body)
                    + (link == null ? "" : "\n[查看详情](" + link + ")"));
            payload.put("markdown", md);
            payload.put("type", type);
            payload.put("timestamp", Instant.now().toString());

            restClientBuilder.build()
                    .post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Webhook push failed: {}", ex.getMessage());
        }
    }
}
