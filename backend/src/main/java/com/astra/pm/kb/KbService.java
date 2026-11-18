package com.astra.pm.kb;

import com.astra.pm.common.ApiException;
import com.astra.pm.workspace.MembershipService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static com.astra.pm.kb.KbDtos.ChatEvent;
import static com.astra.pm.kb.KbDtos.ChatReq;
import static com.astra.pm.kb.KbDtos.CreateBindingReq;
import static com.astra.pm.kb.KbDtos.CreateKbReq;
import static com.astra.pm.kb.KbDtos.KbBindingDto;
import static com.astra.pm.kb.KbDtos.KbDocument;
import static com.astra.pm.kb.KbDtos.KbHealth;
import static com.astra.pm.kb.KbDtos.KbInfo;
import static com.astra.pm.kb.KbDtos.SearchHit;
import static com.astra.pm.kb.KbDtos.SearchReq;
import static com.astra.pm.kb.KbDtos.SearchRes;

/**
 * 知识库适配层：WeKnora 代理 + 绑定关系（按 workspaceId 隔离）。
 *
 * <p>所有查询/上传/删除都先过 {@link MembershipService}；WeKnora 不可用时由
 * {@link WeKnoraClient} 抛 {@link ApiException#upstream}（HTTP 502），前端据此显示“未连接”。
 */
@Slf4j
@Service
public class KbService {

    private static final long STREAM_TIMEOUT_MS = 300_000L;

    private final WeKnoraClient weKnoraClient;
    private final KbBindingRepository bindingRepository;
    private final MembershipService membershipService;
    private final ObjectMapper objectMapper;
    private final Executor executor;

    public KbService(WeKnoraClient weKnoraClient,
                     KbBindingRepository bindingRepository,
                     MembershipService membershipService,
                     ObjectMapper objectMapper,
                     @Qualifier("astraTaskExecutor") Executor executor) {
        this.weKnoraClient = weKnoraClient;
        this.bindingRepository = bindingRepository;
        this.membershipService = membershipService;
        this.objectMapper = objectMapper;
        this.executor = executor;
    }

    // ------------------------------------------------------------------ 契约 7：健康检查

    public KbHealth health() {
        WeKnoraClient.Health health = weKnoraClient.health();
        return new KbHealth(health.ok(), health.message(), health.baseUrl());
    }

    // ------------------------------------------------------------------ 契约 7：知识库

    public List<KbInfo> knowledgeBases(Long workspaceId, Long userId) {
        membershipService.require(workspaceId, userId);
        return weKnoraClient.listKnowledgeBases();
    }

    public KbInfo createKnowledgeBase(Long workspaceId, Long userId, CreateKbReq req) {
        membershipService.requireEditable(workspaceId, userId);
        return weKnoraClient.createKnowledgeBase(req.name(), req.description());
    }

    // ------------------------------------------------------------------ 契约 7：文档

    public List<KbDocument> documents(Long workspaceId, Long userId, String kbId) {
        membershipService.require(workspaceId, userId);
        return weKnoraClient.listKnowledge(kbId);
    }

    public KbDocument uploadDocument(Long workspaceId, Long userId, String kbId, Long projectId, MultipartFile file) {
        membershipService.requireEditable(workspaceId, userId);
        String metadata = null;
        if (projectId != null) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("project_id", projectId);
            meta.put("workspace_id", workspaceId);
            metadata = json(meta);
        }
        return weKnoraClient.uploadFile(kbId, file, metadata);
    }

    public void deleteDocument(Long workspaceId, Long userId, String kbId, String documentId) {
        membershipService.requireEditable(workspaceId, userId);
        weKnoraClient.deleteKnowledge(kbId, documentId);
    }

    // ------------------------------------------------------------------ 契约 7：检索

    public SearchRes search(Long workspaceId, Long userId, SearchReq req) {
        membershipService.require(workspaceId, userId);
        List<SearchHit> hits = weKnoraClient.search(req.query(), req.kbIds(), req.matchCount());
        return new SearchRes(hits);
    }

    // ------------------------------------------------------------------ 契约 7：问答（SSE 透传）

    /** 事件名统一为 delta / citation / done / error，data 为 JSON（text/plain 透传，避免被二次编码）。 */
    public SseEmitter chat(Long workspaceId, Long userId, ChatReq req) {
        membershipService.require(workspaceId, userId);
        String query = req.query() == null ? "" : req.query().trim();
        if (query.isEmpty()) {
            throw ApiException.badRequest("问题不能为空");
        }
        List<String> kbIds = req.kbIds() == null ? List.of() : List.copyOf(req.kbIds());
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        executor.execute(() -> streamChat(emitter, req.sessionId(), query, kbIds));
        return emitter;
    }

    private void streamChat(SseEmitter emitter, String sessionId, String query, List<String> kbIds) {
        String sid = sessionId;
        try {
            if (sid == null || sid.isBlank()) {
                sid = weKnoraClient.createSession();
            }
            String activeSession = sid;
            weKnoraClient.chatStream(activeSession, query, kbIds, event -> {
                if ("answer".equals(event.responseType())) {
                    if (!send(emitter, new ChatEvent("delta", json(Map.of("text", event.delta()))))) {
                        throw new ClientGoneException();
                    }
                } else if ("references".equals(event.responseType())) {
                    if (!send(emitter, new ChatEvent("citation", json(Map.of("references", event.references()))))) {
                        throw new ClientGoneException();
                    }
                }
            });
            send(emitter, new ChatEvent("done", json(Map.of("sessionId", activeSession))));
            completeQuietly(emitter);
        } catch (ClientGoneException e) {
            completeQuietly(emitter);
        } catch (ApiException e) {
            send(emitter, new ChatEvent("error", json(Map.of("message", e.getMessage()))));
            completeQuietly(emitter);
        } catch (RuntimeException e) {
            log.error("WeKnora 对话流失败", e);
            send(emitter, new ChatEvent("error", json(Map.of("message", "知识库对话失败：" + e.getMessage()))));
            completeQuietly(emitter);
        }
    }

    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException ignored) {
            // 客户端已断开时 complete 会抛 IllegalStateException，忽略即可
        }
    }

    private boolean send(SseEmitter emitter, ChatEvent chatEvent) {
        try {
            emitter.send(SseEmitter.event().name(chatEvent.event()).data(chatEvent.data(), MediaType.TEXT_PLAIN));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    // ------------------------------------------------------------------ 契约 7：绑定关系（按工作区隔离）

    @Transactional(readOnly = true)
    public List<KbBindingDto> bindings(Long workspaceId, Long userId) {
        membershipService.require(workspaceId, userId);
        return bindingRepository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public KbBindingDto createBinding(Long workspaceId, Long userId, CreateBindingReq req) {
        membershipService.requireEditable(workspaceId, userId);
        String kbId = req.kbId().trim();
        boolean exists = bindingRepository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .anyMatch(b -> kbId.equals(b.getKbId()) && sameProject(b.getProjectId(), req.projectId()));
        if (exists) {
            throw ApiException.conflict("该知识库已绑定到当前工作区");
        }
        KbBinding binding = new KbBinding();
        binding.setWorkspaceId(workspaceId);
        binding.setKbId(kbId);
        binding.setKbName(req.kbName() == null || req.kbName().isBlank() ? kbId : req.kbName().trim());
        binding.setProjectId(req.projectId());
        binding.setDescription(req.description());
        binding.setEnabled(true);
        return toDto(bindingRepository.save(binding));
    }

    @Transactional
    public void deleteBinding(Long workspaceId, Long userId, Long bindingId) {
        membershipService.requireEditable(workspaceId, userId);
        KbBinding binding = bindingRepository.findById(bindingId)
                .filter(b -> workspaceId.equals(b.getWorkspaceId()))
                .orElseThrow(() -> ApiException.notFound("绑定关系不存在"));
        bindingRepository.delete(binding);
    }

    private KbBindingDto toDto(KbBinding binding) {
        return new KbBindingDto(binding.getId(), binding.getKbId(), binding.getKbName(),
                binding.getProjectId(), binding.getDescription(), binding.isEnabled());
    }

    private static boolean sameProject(Long left, Long right) {
        return left == null ? right == null : left.equals(right);
    }

    /** 客户端断开（浏览器关闭/切页）时用来中断上游 SSE 读取，不当作错误。 */
    private static final class ClientGoneException extends RuntimeException {
        private ClientGoneException() {
            super(null, null, false, false);
        }
    }
}
