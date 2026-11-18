package com.astra.pm.kb;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

import static com.astra.pm.kb.KbDtos.ChatReq;
import static com.astra.pm.kb.KbDtos.CreateBindingReq;
import static com.astra.pm.kb.KbDtos.CreateKbReq;
import static com.astra.pm.kb.KbDtos.KbBindingDto;
import static com.astra.pm.kb.KbDtos.KbDocument;
import static com.astra.pm.kb.KbDtos.KbHealth;
import static com.astra.pm.kb.KbDtos.KbInfo;
import static com.astra.pm.kb.KbDtos.SearchReq;
import static com.astra.pm.kb.KbDtos.SearchRes;

/** 契约第 7 节：知识库（WeKnora 适配）。 */
@Tag(name = "知识库")
@RestController
@RequestMapping("/kb")
@RequiredArgsConstructor
public class KbController {

    private final KbService kbService;

    /** 前端用它判断“未连接”，因此连通性失败也要 200 + connected=false，不抛 502。 */
    @GetMapping("/health")
    public ApiResponse<KbHealth> health() {
        return ApiResponse.ok(kbService.health());
    }

    @GetMapping("/knowledge-bases")
    public ApiResponse<List<KbInfo>> knowledgeBases(@RequestHeader("X-Workspace-Id") Long workspaceId) {
        return ApiResponse.ok(kbService.knowledgeBases(workspaceId, AuthContext.userId()));
    }

    @PostMapping("/knowledge-bases")
    public ApiResponse<KbInfo> createKnowledgeBase(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                    @Valid @RequestBody CreateKbReq req) {
        return ApiResponse.ok(kbService.createKnowledgeBase(workspaceId, AuthContext.userId(), req));
    }

    @GetMapping("/bindings")
    public ApiResponse<List<KbBindingDto>> bindings(@RequestHeader("X-Workspace-Id") Long workspaceId) {
        return ApiResponse.ok(kbService.bindings(workspaceId, AuthContext.userId()));
    }

    @PostMapping("/bindings")
    public ApiResponse<KbBindingDto> createBinding(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                    @Valid @RequestBody CreateBindingReq req) {
        return ApiResponse.ok(kbService.createBinding(workspaceId, AuthContext.userId(), req));
    }

    @DeleteMapping("/bindings/{id}")
    public ApiResponse<Void> deleteBinding(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                          @PathVariable Long id) {
        kbService.deleteBinding(workspaceId, AuthContext.userId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/knowledge-bases/{kbId}/documents")
    public ApiResponse<List<KbDocument>> documents(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                  @PathVariable String kbId) {
        return ApiResponse.ok(kbService.documents(workspaceId, AuthContext.userId(), kbId));
    }

    @PostMapping(value = "/knowledge-bases/{kbId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<KbDocument> uploadDocument(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                 @PathVariable String kbId,
                                                 @RequestPart("file") MultipartFile file,
                                                 @RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(kbService.uploadDocument(workspaceId, AuthContext.userId(), kbId, projectId, file));
    }

    @DeleteMapping("/knowledge-bases/{kbId}/documents/{docId}")
    public ApiResponse<Void> deleteDocument(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                            @PathVariable String kbId,
                                            @PathVariable String docId) {
        kbService.deleteDocument(workspaceId, AuthContext.userId(), kbId, docId);
        return ApiResponse.ok();
    }

    @PostMapping("/search")
    public ApiResponse<SearchRes> search(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                         @Valid @RequestBody SearchReq req) {
        return ApiResponse.ok(kbService.search(workspaceId, AuthContext.userId(), req));
    }

    /** SSE：event 名 delta/citation/done/error，data 为 JSON。 */
    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestHeader("X-Workspace-Id") Long workspaceId,
                           @Valid @RequestBody ChatReq req) {
        return kbService.chat(workspaceId, AuthContext.userId(), req);
    }
}
