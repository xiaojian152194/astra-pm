package com.astra.pm.kb;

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
@Table(name = "kb_binding", indexes = @Index(name = "idx_kb_ws", columnList = "workspaceId"))
public class KbBinding extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    /** 为空表示整工作区可用 */
    private Long projectId;

    @Column(nullable = false, length = 120)
    private String kbId;

    @Column(nullable = false, length = 200)
    private String kbName;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private boolean enabled = true;
}
