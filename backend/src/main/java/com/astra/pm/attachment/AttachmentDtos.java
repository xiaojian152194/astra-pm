package com.astra.pm.attachment;

import java.time.Instant;

/**
 * 附件相关 DTO。见 docs/api-contract.md 第 8 节。
 */
public final class AttachmentDtos {

    private AttachmentDtos() {
    }

    /**
     * AttachmentDto{id,filename,contentType,size,url,createdAt}
     * url 为下载地址（含 context-path /api）。
     */
    public record AttachmentDto(
            Long id,
            String filename,
            String contentType,
            long size,
            String url,
            Instant createdAt
    ) {
        public static AttachmentDto of(Attachment a) {
            return new AttachmentDto(a.getId(), a.getFilename(), a.getContentType(), a.getSize(),
                    downloadUrl(a.getId()), a.getCreatedAt());
        }

        public static String downloadUrl(Long attachmentId) {
            return "/api/attachments/" + attachmentId + "/download";
        }
    }
}
