package com.astra.pm.kb;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 知识库适配层 DTO（契约第 7 节）。全部 record，访问器为 {@code x()}。
 * 字段口径见 docs/api-contract.md 第 7 节 + docs/weknora-api-spec.md。
 */
public final class KbDtos {

    private KbDtos() {
    }

    /** GET/POST /kb/knowledge-bases 的条目。 */
    public record KbInfo(String id,
                         String name,
                         String description,
                         int documentCount,
                         String updatedAt) {
    }

    public record CreateKbReq(@NotBlank(message = "知识库名称不能为空") String name,
                              String description) {
    }

    /** 文档对象：对齐 WeKnora Knowledge（parse_status 保守透传，前端按 completed/failed 之外一律“进行中”处理）。 */
    public record KbDocument(String id,
                             String title,
                             String fileName,
                             String parseStatus,
                             long size,
                             String createdAt,
                             String errorMessage) {
    }

    /** 检索命中项（WeKnora SearchResult 的常用子集）。 */
    public record SearchHit(String chunkId,
                            String content,
                            double score,
                            String documentId,
                            String documentTitle) {
    }

    public record SearchRes(List<SearchHit> results) {
    }

    public record SearchReq(@NotEmpty(message = "kbIds 不能为空") List<String> kbIds,
                            @NotBlank(message = "query 不能为空") String query,
                            Integer matchCount) {
    }

    public record ChatReq(List<String> kbIds,
                          @NotBlank(message = "query 不能为空") String query,
                          String sessionId) {
    }

    /** 契约 7 节：KbBindingDto{id,kbId,kbName,projectId,description,enabled}。 */
    public record KbBindingDto(Long id,
                               String kbId,
                               String kbName,
                               Long projectId,
                               String description,
                               boolean enabled) {
    }

    public record CreateBindingReq(@NotBlank(message = "kbId 不能为空") String kbId,
                                   String kbName,
                                   Long projectId,
                                   String description) {
    }

    /** 契约 7 节：GET /kb/health → {connected,message,baseUrl}。 */
    public record KbHealth(boolean connected, String message, String baseUrl) {
    }

    /** 透传给浏览器的一条 SSE 事件：event ∈ delta/citation/done/error，data 为已序列化 JSON。 */
    public record ChatEvent(String event, String data) {
    }
}
