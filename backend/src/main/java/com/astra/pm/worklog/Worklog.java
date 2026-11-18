package com.astra.pm.worklog;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(name = "worklog", indexes = {
        @Index(name = "idx_wl_task", columnList = "taskId"),
        @Index(name = "idx_wl_project", columnList = "projectId")
})
public class Worklog extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    @Column(nullable = false)
    private Long projectId;

    @Column(nullable = false)
    private Long taskId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal hours;

    @Column(nullable = false)
    private LocalDate workDate;

    @Column(length = 500)
    private String note;
}
