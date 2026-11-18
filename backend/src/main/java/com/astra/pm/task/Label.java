package com.astra.pm.task;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "label", uniqueConstraints = @UniqueConstraint(columnNames = {"workspaceId", "name"}))
public class Label extends BaseEntity {

    @Column(nullable = false)
    private Long workspaceId;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(length = 20)
    private String color = "#64748B";
}
