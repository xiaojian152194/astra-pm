package com.astra.pm.ai;

import com.astra.pm.common.ApiException;
import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.setting.SettingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;

/**
 * AI 接口。SSE 一律返回 SseEmitter(0L)（不超时），真正的模型调用跑在独立线程里，
 * 事件名与字段严格按 docs/api-contract.md §6；任何异常都先补一条 error 事件再 complete。
 */
@Slf4j
@Tag(name = "AI 助手")
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiChatService chatService;
    private final AiInsightService insightService;
    private final LlmClient llmClient;
    private final SettingService settingService;
    private final ObjectMapper objectMapper;
    private final ApplicationContext applicationContext;

    // ==== 配置 ====

    @GetMapping("/config")
    public ApiResponse<AiConfigResponse> config() {
        // 只回显 enabled/configured/model/baseUrl，apiKey 绝不下发
        return ApiResponse.ok(new AiConfigResponse(
                settingService.bool(SettingService.FEATURE_AI),
                llmClient.isConfigured(),
                llmClient.model(),
                llmClient.baseUrl()));
    }

    /**
     * 可用模型列表：走 OpenAI 兼容的 /v1/models，Ollama 云与本地 Ollama 都支持，
     * 设置页用它做下拉候选项（不需要先保存配置，读的是已保存的设置）。
     */
    @GetMapping("/models")
    public ApiResponse<LlmClient.ModelList> models() {
        return ApiResponse.ok(llmClient.listModels());
    }

    // ==== 会话 ====

    @GetMapping("/conversations")
    public ApiResponse<List<AiConversationDto>> conversations(
            @RequestHeader("X-Workspace-Id") Long workspaceId) {
        return ApiResponse.ok(chatService.listConversations(workspaceId, AuthContext.userId()));
    }

    @PostMapping("/conversations")
    public ApiResponse<AiConversationDto> createConversation(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestBody(required = false) AiConversationDto.CreateRequest request) {
        return ApiResponse.ok(chatService.createConversation(workspaceId, AuthContext.userId(), request));
    }

    @DeleteMapping("/conversations/{id}")
    public ApiResponse<Void> deleteConversation(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                @PathVariable Long id) {
        chatService.deleteConversation(workspaceId, AuthContext.userId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/conversations/{id}/messages")
    public ApiResponse<List<AiMessageDto>> messages(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                    @PathVariable Long id) {
        return ApiResponse.ok(chatService.messages(workspaceId, AuthContext.userId(), id));
    }

    // ==== 对话（SSE） ====

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestHeader("X-Workspace-Id") Long workspaceId,
                           @Valid @RequestBody AiChatRequest request) {
        // 鉴权上下文属于请求线程，必须先取出来再切线程
        Long userId = AuthContext.userId();
        SseEmitter emitter = new SseEmitter(0L);
        Consumer<SseEvent> sink = event -> {
            String json;
            try {
                json = objectMapper.writeValueAsString(event.data());
            } catch (Exception e) {
                json = "{}";
            }
            try {
                emitter.send(SseEmitter.event()
                        .name(event.name())
                        .data(json, MediaType.TEXT_PLAIN));
            } catch (IOException | IllegalStateException e) {
                // 浏览器断开/已完成：向上抛出，终止本轮生成
                throw new ClientGoneException();
            }
        };

        Runnable job = () -> {
            try {
                chatService.chat(workspaceId, userId, request, sink);
            } catch (ClientGoneException e) {
                log.debug("AI 对话客户端已断开（workspaceId={}, userId={}）", workspaceId, userId);
            } catch (Exception e) {
                log.warn("AI 对话失败（workspaceId={}, userId={}）: {}", workspaceId, userId, messageOf(e));
                try {
                    sink.accept(SseEvent.error(messageOf(e)));
                } catch (Exception ignored) {
                    // 客户端已断开，error 也发不出去
                }
            } finally {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // 已完成或已断开
                }
            }
        };
        try {
            executor().execute(job);
        } catch (Exception e) {
            // 线程池拒绝：不能让请求一直挂着
            emitter.completeWithError(e);
        }
        return emitter;
    }

    // ==== 内置技能 ====

    @PostMapping("/breakdown")
    public ApiResponse<AiBreakdownDtos.BreakdownResponse> breakdown(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestBody AiBreakdownDtos.BreakdownRequest request) {
        return ApiResponse.ok(insightService.breakdown(workspaceId, AuthContext.userId(), request));
    }

    @PostMapping("/breakdown/apply")
    public ApiResponse<AiBreakdownDtos.ApplyResponse> applyBreakdown(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestBody AiBreakdownDtos.ApplyRequest request) {
        return ApiResponse.ok(insightService.applyBreakdown(workspaceId, AuthContext.userId(), request));
    }

    @PostMapping("/weekly-report")
    public ApiResponse<AiInsightDtos.WeeklyReportResponse> weeklyReport(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestBody(required = false) AiInsightDtos.WeeklyReportRequest request) {
        return ApiResponse.ok(insightService.weeklyReport(workspaceId, AuthContext.userId(), request));
    }

    @PostMapping("/risk-scan")
    public ApiResponse<AiInsightDtos.RiskScanResponse> riskScan(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestBody(required = false) AiInsightDtos.RiskScanRequest request) {
        return ApiResponse.ok(insightService.riskScan(workspaceId, AuthContext.userId(), request));
    }

    @GetMapping("/usage")
    public ApiResponse<AiUsageSummary> usage(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                             @RequestParam(defaultValue = "30") int days) {
        return ApiResponse.ok(chatService.usage(workspaceId, AuthContext.userId(), days));
    }

    // ==== 内部 ====

    /** 复用项目里已有的 astraTaskExecutor（见 config/AsyncConfig），拿不到就退回公共池 */
    private Executor executor() {
        try {
            return applicationContext.getBean("astraTaskExecutor", Executor.class);
        } catch (Exception e) {
            return ForkJoinPool.commonPool();
        }
    }

    private static String messageOf(Throwable e) {
        if (e instanceof ApiException apiException) {
            return apiException.getMessage();
        }
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    /** 客户端断开：不写日志堆栈，也不再下发任何事件 */
    private static final class ClientGoneException extends RuntimeException {
        private ClientGoneException() {
            super("client gone", null, false, false);
        }
    }
}
