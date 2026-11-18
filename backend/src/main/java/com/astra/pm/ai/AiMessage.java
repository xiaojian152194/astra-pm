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
@Table(name = "ai_message", indexes = @Index(name = "idx_msg_conv", columnList = "conversationId"))
public class AiMessage extends BaseEntity {

    @Column(nullable = false)
    private Long conversationId;

    /** user | assistant | tool | system */
    @Column(nullable = false, length = 20)
    private String role;

    @Column(columnDefinition = "TEXT")
    private String content;

    /** 工具调用记录（JSON 数组） */
    @Column(columnDefinition = "TEXT")
    private String toolCalls;

    /** 引用片段（JSON 数组） */
    @Column(columnDefinition = "TEXT")
    private String citations;
}
