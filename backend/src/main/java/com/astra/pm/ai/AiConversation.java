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
@Table(name = "ai_conversation", indexes = @Index(name = "idx_conv_user", columnList = "userId"))
public class AiConversation extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    private Long projectId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, length = 200)
    private String title = "新的对话";
}
