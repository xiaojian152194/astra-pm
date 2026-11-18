package com.astra.pm.activity;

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
@Table(name = "activity", indexes = {
        @Index(name = "idx_act_ws", columnList = "workspaceId"),
        @Index(name = "idx_act_project", columnList = "projectId")
})
public class Activity extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    private Long projectId;

    private Long taskId;

    @Column(nullable = false)
    private Long actorId;

    /** TASK_CREATED / TASK_UPDATED / TASK_STATUS_CHANGED / COMMENT_ADDED / PROJECT_CREATED ... */
    @Column(nullable = false, length = 40)
    private String type;

    @Column(nullable = false, length = 300)
    private String summary;

    @Column(columnDefinition = "TEXT")
    private String payload;
}
