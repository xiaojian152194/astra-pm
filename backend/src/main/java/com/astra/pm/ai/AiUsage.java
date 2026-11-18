package com.astra.pm.ai;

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
@Table(name = "ai_usage", indexes = @Index(name = "idx_usage_ws", columnList = "workspaceId"))
public class AiUsage extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    @Column(nullable = false)
    private Long userId;

    /** chat / breakdown / weekly-report / risk-scan / kb-chat */
    @Column(nullable = false, length = 40)
    private String kind;

    @Column(length = 80)
    private String model;

    private Integer promptTokens = 0;

    private Integer completionTokens = 0;

    private long latencyMs;

    @Column(nullable = false)
    private boolean success = true;

    @Column(length = 500)
    private String errorMessage;
}
