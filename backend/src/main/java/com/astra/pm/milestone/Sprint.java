package com.astra.pm.milestone;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(name = "sprint", indexes = @Index(name = "idx_sprint_project", columnList = "projectId"))
public class Sprint extends BaseEntity {

    @Column(nullable = false)
    private Long projectId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(length = 1000)
    private String goal;

    private LocalDate startDate;

    private LocalDate endDate;

    /** PLANNED / ACTIVE / COMPLETED */
    @Column(nullable = false, length = 20)
    private String status = "PLANNED";
}
