package com.astra.pm.task;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

@Getter
@Setter
@Entity
@Table(name = "task", indexes = {
        @Index(name = "idx_task_project", columnList = "projectId"),
        @Index(name = "idx_task_assignee", columnList = "assigneeId"),
        @Index(name = "idx_task_ws", columnList = "workspaceId")
})
public class Task extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    @Column(nullable = false)
    private Long projectId;

    private Long parentId;

    @Column(nullable = false, length = 20)
    private String taskKey;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status = TaskStatus.TODO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskPriority priority = TaskPriority.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskType type = TaskType.TASK;

    private Long assigneeId;

    @Column(nullable = false)
    private Long reporterId;

    private Long sprintId;

    private Long milestoneId;

    private LocalDate startDate;

    private LocalDate dueDate;

    private Instant completedAt;

    private BigDecimal estimateHours;

    @Column(nullable = false)
    private Integer boardRank = 0;

    @Column(nullable = false)
    private boolean archived = false;

    private Instant lastActivityAt;

    @ManyToMany
    @JoinTable(name = "task_label",
            joinColumns = @JoinColumn(name = "taskId"),
            inverseJoinColumns = @JoinColumn(name = "labelId"))
    private Set<Label> labels = new LinkedHashSet<>();
}
