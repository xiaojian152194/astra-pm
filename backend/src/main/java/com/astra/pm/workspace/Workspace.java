package com.astra.pm.workspace;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "workspace")
public class Workspace extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, unique = true, length = 60)
    private String slug;

    @Column(length = 500)
    private String description;

    @Column(length = 20)
    private String color = "#4F46E5";

    @Column(nullable = false)
    private Long ownerId;

    @Column(nullable = false)
    private boolean archived = false;
}
