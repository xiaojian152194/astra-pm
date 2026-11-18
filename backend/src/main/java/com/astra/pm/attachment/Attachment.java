package com.astra.pm.attachment;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "attachment", indexes = @Index(name = "idx_att_task", columnList = "taskId"))
public class Attachment extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    private Long projectId;

    private Long taskId;

    @Column(nullable = false)
    private Long uploaderId;

    @Column(nullable = false, length = 300)
    private String filename;

    @Column(length = 160)
    private String contentType;

    @Column(nullable = false)
    private long size;

    @Column(nullable = false, length = 500)
    private String storageKey;

    /** local | minio */
    @Column(nullable = false, length = 20)
    private String storageType = "local";
}
