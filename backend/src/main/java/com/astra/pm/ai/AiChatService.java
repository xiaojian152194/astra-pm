package com.astra.pm.ai;

import com.astra.pm.common.ApiException;
import com.astra.pm.project.ProjectRepository;
import com.astra.pm.setting.SettingService;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.MembershipService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * AI 对话编排：用户消息 → 多轮工具调用（最多 5 轮）→ 文本结论。
 * 事件通过 Consumer&lt;SseEvent&gt; 回调给 Controller，本类不直接依赖 SseEmitter，
 * 也保证跑在流式线程里时不持有任何 JPA 懒加载对象。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatService {

    private static final int MAX_TOOL_ROUNDS = 5;
    private static final int MAX_CITATIONS = 6;
    private static final int TITLE_LIMIT = 20;
    private static final int TOOL_RESULT_LIMIT = 8000;

    private final LlmClient llmClient;
    private final AiToolRegistry toolRegistry;
    private final AiConversationRepository conversationRepository;
    private final AiMessageRepository messageRepository;
    private final AiUsageRepository usageRepository;
    private final AiUsageStatsRepository usageStatsRepository;
    private final MembershipService membershipService;
    private final SettingService settingService;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    // ==== 对话 ====

    public void chat(Long workspaceId, Long userId, AiChatRequest request, Consumer<SseEvent> sink) {
        long startNanos = System.nanoTime();
        String model = llmClient.model();
        int promptTokens = 0;
        int completionTokens = 0;
        boolean success = false;
        String errorMessage = null;
        try {
            ensureEnabled();
            membershipService.require(workspaceId, userId);
            if (request == null || request.message() == null || request.message().isBlank()) {
                throw ApiException.badRequest("消息不能为空");
            }

            AiConversation conversation = resolveConversation(workspaceId, userId, request);
            Long projectId = conversation.getProjectId() != null ? conversation.getProjectId() : request.projectId();

            AiMessage userMessage = saveMessage(conversation.getId(), "user",
                    request.message().trim(), null, null);
            if (userMessage == null) {
                throw ApiException.upstream("保存用户消息失败");
            }

            List<LlmClient.ChatMessage> messages = buildMessages(workspaceId, userId, conversation, projectId);
            AiToolRegistry.ToolContext context = new AiToolRegistry.ToolContext(
                    workspaceId, userId, projectId, request.kbIds());
            List<AiToolRegistry.ToolDef> tools = toolRegistry.toolsFor(context);

            StringBuilder answer = new StringBuilder();
            List<Map<String, Object>> toolLog = new ArrayList<>();
            List<Map<String, Object>> citations = new ArrayList<>();
            LlmClient.ChatResult last = null;

            for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
                last = llmClient.streamChat(messages, tools, chunk -> {
                    if (chunk.text() != null && !chunk.text().isEmpty()) {
                        answer.append(chunk.text());
                        sink.accept(SseEvent.delta(chunk.text()));
                    }
                });
                promptTokens += last.usage().promptTokens();
                completionTokens += last.usage().completionTokens();
                if (!last.hasToolCalls()) {
                    break;
                }

                messages.add(LlmClient.ChatMessage.assistant(last.content(), last.toolCalls()));
                for (LlmClient.ToolCall call : last.toolCalls()) {
                    JsonNode args = parseArguments(call.arguments());
                    sink.accept(SseEvent.tool(call.name(), "running", args, null));

                    Map<String, Object> record = new LinkedHashMap<>();
                    record.put("id", call.id());
                    record.put("name", call.name());
                    record.put("args", args);
                    Object eventResult;
                    String resultText;
                    try {
                        AiToolRegistry.ToolDef def = toolRegistry.find(tools, call.name());
                        if (def == null) {
                            throw ApiException.badRequest("未知工具: " + call.name());
                        }
                        Object value = def.handler().apply(args);
                        eventResult = value;
                        resultText = objectMapper.writeValueAsString(value);
                        record.put("result", value);
                    } catch (Exception e) {
                        String message = messageOf(e);
                        eventResult = Map.of("error", message);
                        resultText = "{\"error\":\"" + message.replace("\"", "'") + "\"}";
                        record.put("error", message);
                        log.info("AI 工具 {} 执行失败: {}", call.name(), message);
                    }

                    sink.accept(SseEvent.tool(call.name(), "done", args, eventResult));
                    toolLog.add(record);
                    messages.add(LlmClient.ChatMessage.tool(call.id(), truncate(resultText, TOOL_RESULT_LIMIT)));

                    if ("kb_search".equals(call.name()) && eventResult instanceof List<?> list) {
                        for (Object item : list) {
                            Map<String, Object> citation = toCitation(item);
                            if (citation != null && citations.size() < MAX_CITATIONS) {
                                citations.add(citation);
                                sink.accept(SseEvent.citation(citation));
                            }
                        }
                    }
                }
            }

            // 轮次用尽仍在调工具：再要一次纯文本结论，避免前端只看到工具日志
            if (last != null && last.hasToolCalls()) {
                messages.add(LlmClient.ChatMessage.user(
                        "请基于上面工具返回的真实数据，用中文直接给出最终结论，不要再调用任何工具。"));
                LlmClient.ChatResult finish = llmClient.chat(messages, List.of());
                promptTokens += finish.usage().promptTokens();
                completionTokens += finish.usage().completionTokens();
                if (finish.content() != null && !finish.content().isBlank()) {
                    answer.append(finish.content());
                    sink.accept(SseEvent.delta(finish.content()));
                }
            }

            if (answer.toString().isBlank()) {
                throw ApiException.upstream("模型没有返回内容，请稍后重试");
            }

            AiMessage assistantMessage = saveMessage(conversation.getId(), "assistant",
                    answer.toString(), toolLog, citations);
            conversationRepository.save(conversation);

            sink.accept(SseEvent.usage(promptTokens, completionTokens));
            sink.accept(SseEvent.done(conversation.getId(),
                    assistantMessage == null ? null : assistantMessage.getId()));
            success = true;
        } catch (RuntimeException e) {
            errorMessage = messageOf(e);
            throw e;
        } catch (Exception e) {
            errorMessage = messageOf(e);
            throw ApiException.upstream("AI 对话失败: " + messageOf(e));
        } finally {
            recordUsage(workspaceId, userId, "chat", model, promptTokens, completionTokens,
                    (System.nanoTime() - startNanos) / 1_000_000L, success, errorMessage);
        }
    }

    public List<AiConversationDto> listConversations(Long workspaceId, Long userId) {
        membershipService.require(workspaceId, userId);
        return conversationRepository
                .findTop50ByWorkspaceIdAndUserIdOrderByUpdatedAtDesc(workspaceId, userId).stream()
                .map(AiConversationDto::of)
                .toList();
    }

    public AiConversationDto createConversation(Long workspaceId, Long userId,
                                                 AiConversationDto.CreateRequest request) {
        membershipService.require(workspaceId, userId);
        AiConversation conversation = new AiConversation();
        conversation.setWorkspaceId(workspaceId);
        conversation.setUserId(userId);
        conversation.setProjectId(request == null ? null : request.projectId());
        String title = request == null ? null : request.title();
        conversation.setTitle(title == null || title.isBlank() ? "新的对话" : truncate(title.trim(), 200));
        return AiConversationDto.of(conversationRepository.save(conversation));
    }

    @Transactional
    public void deleteConversation(Long workspaceId, Long userId, Long conversationId) {
        membershipService.require(workspaceId, userId);
        AiConversation conversation = loadConversation(workspaceId, userId, conversationId);
        messageRepository.deleteByConversationId(conversation.getId());
        conversationRepository.delete(conversation);
    }

    public List<AiMessageDto> messages(Long workspaceId, Long userId, Long conversationId) {
        membershipService.require(workspaceId, userId);
        loadConversation(workspaceId, userId, conversationId);
        List<AiMessageDto> out = new ArrayList<>();
        for (AiMessage message : messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId)) {
            out.add(new AiMessageDto(message.getId(), message.getRole(), message.getContent(),
                    readJson(message.getToolCalls()), readJson(message.getCitations()), message.getCreatedAt()));
        }
        return out;
    }

    // ==== 用量 ====

    public AiUsageSummary usage(Long workspaceId, Long userId, int days) {
        membershipService.require(workspaceId, userId);
        int span = Math.max(1, Math.min(days, 365));
        Instant since = Instant.now().minus(Duration.ofDays(span));
        long calls = 0;
        long promptTokens = 0;
        long completionTokens = 0;
        try {
            for (AiUsage item : usageStatsRepository
                    .findByWorkspaceIdAndCreatedAtGreaterThanEqual(workspaceId, since)) {
                calls++;
                promptTokens += item.getPromptTokens() == null ? 0 : item.getPromptTokens();
                completionTokens += item.getCompletionTokens() == null ? 0 : item.getCompletionTokens();
            }
        } catch (Exception e) {
            log.warn("读取 AI 用量失败: {}", e.getMessage());
        }
        return new AiUsageSummary(calls, promptTokens, completionTokens, span);
    }

    /** 成功/失败都写审计；写失败只记日志，不影响主流程 */
    public void recordUsage(Long workspaceId, Long userId, String kind, String model,
                            int promptTokens, int completionTokens, long latencyMs,
                            boolean success, String errorMessage) {
        try {
            AiUsage usage = new AiUsage();
            usage.setWorkspaceId(workspaceId);
            usage.setUserId(userId);
            usage.setKind(kind);
            usage.setModel(truncate(model, 80));
            usage.setPromptTokens(Math.max(0, promptTokens));
            usage.setCompletionTokens(Math.max(0, completionTokens));
            usage.setLatencyMs(latencyMs);
            usage.setSuccess(success);
            usage.setErrorMessage(errorMessage == null ? null : truncate(errorMessage, 500));
            usageRepository.save(usage);
        } catch (Exception e) {
            log.warn("写入 AI 用量失败: {}", e.getMessage());
        }
    }

    // ==== 内部 ====

    public void ensureEnabled() {
        if (!settingService.bool(SettingService.FEATURE_AI)) {
            throw ApiException.forbidden("AI 助手已在设置中关闭，请联系管理员开启");
        }
    }

    private AiConversation resolveConversation(Long workspaceId, Long userId, AiChatRequest request) {
        if (request.conversationId() != null) {
            return loadConversation(workspaceId, userId, request.conversationId());
        }
        AiConversation conversation = new AiConversation();
        conversation.setWorkspaceId(workspaceId);
        conversation.setUserId(userId);
        conversation.setProjectId(request.projectId());
        // 标题取首条消息前 20 字
        conversation.setTitle(truncate(request.message().trim(), TITLE_LIMIT));
        return conversationRepository.save(conversation);
    }

    private AiConversation loadConversation(Long workspaceId, Long userId, Long conversationId) {
        AiConversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> ApiException.notFound("对话不存在"));
        if (!workspaceId.equals(conversation.getWorkspaceId()) || !userId.equals(conversation.getUserId())) {
            throw ApiException.forbidden("无权访问该对话");
        }
        return conversation;
    }

    private List<LlmClient.ChatMessage> buildMessages(Long workspaceId, Long userId,
                                                      AiConversation conversation, Long projectId) {
        List<AiMessage> history = new ArrayList<>(
                messageRepository.findTop20ByConversationIdOrderByCreatedAtDesc(conversation.getId()));
        Collections.reverse(history);

        String userName = userRepository.findById(userId).map(AppUser::getDisplayName).orElse(null);
        String projectContext = null;
        if (projectId != null) {
            projectContext = projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                    .map(p -> "当前对话绑定的项目：" + p.getName() + "（" + p.getProjectKey()
                            + "，projectId=" + p.getId() + "），用户没指定项目时默认用它。")
                    .orElse(null);
        }
        boolean kbEnabled = false;
        try {
            kbEnabled = settingService.bool(SettingService.FEATURE_KB);
        } catch (Exception ignored) {
            // 配置读失败不影响对话
        }

        List<LlmClient.ChatMessage> out = new ArrayList<>();
        out.add(LlmClient.ChatMessage.system(
                PromptTemplates.systemPrompt(userName, LocalDate.now(), projectContext, kbEnabled)));
        for (AiMessage message : history) {
            if (message.getContent() == null || message.getContent().isBlank()) {
                continue;
            }
            if ("user".equals(message.getRole())) {
                out.add(LlmClient.ChatMessage.user(message.getContent()));
            } else if ("assistant".equals(message.getRole())) {
                out.add(LlmClient.ChatMessage.assistant(message.getContent(), null));
            }
        }
        return out;
    }

    private AiMessage saveMessage(Long conversationId, String role, String content,
                                  List<Map<String, Object>> toolCalls, List<Map<String, Object>> citations) {
        try {
            AiMessage message = new AiMessage();
            message.setConversationId(conversationId);
            message.setRole(role);
            message.setContent(content);
            if (toolCalls != null && !toolCalls.isEmpty()) {
                message.setToolCalls(objectMapper.writeValueAsString(toolCalls));
            }
            if (citations != null && !citations.isEmpty()) {
                message.setCitations(objectMapper.writeValueAsString(citations));
            }
            return messageRepository.save(message);
        } catch (Exception e) {
            log.warn("保存 AI 消息失败: {}", e.getMessage());
            return null;
        }
    }

    private JsonNode parseArguments(String raw) {
        if (raw == null || raw.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            return node != null && node.isObject() ? node : objectMapper.createObjectNode();
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private JsonNode readJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> toCitation(Object item) {
        if (!(item instanceof Map<?, ?> raw)) {
            return null;
        }
        Map<String, Object> citation = new LinkedHashMap<>();
        citation.put("content", truncate(stringOf(raw.get("content")), 300));
        citation.put("score", raw.get("score"));
        citation.put("documentId", raw.get("documentId"));
        citation.put("documentTitle", raw.get("documentTitle"));
        citation.put("chunkId", raw.get("chunkId"));
        return citation;
    }

    private static String stringOf(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String messageOf(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    private static String truncate(String value, int limit) {
        if (value == null) {
            return null;
        }
        return value.length() <= limit ? value : value.substring(0, limit);
    }
}
