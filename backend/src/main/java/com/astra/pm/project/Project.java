package com.astra.pm.project;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(name = "project", indexes = {
        @Index(name = "idx_project_ws", columnList = "workspaceId")
})
public class Project extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 10)
    private String projectKey;

    @Column(length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectStatus status = ProjectStatus.ACTIVE;

    @Column(length = 20)
    private String color = "#4F46E5";

    @Column(nullable = false)
    private Long ownerId;

    private LocalDate startDate;

    private LocalDate dueDate;

    /** 任务序号，用于生成 AST-12 这类编号 */
    @Column(nullable = false)
    private Long taskSeq = 0L;

    @Column(nullable = false)
    private boolean archived = false;

    private Instant lastActivityAt;
}
