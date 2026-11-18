package com.astra.pm.user;

import com.astra.pm.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "app_user")
public class AppUser extends BaseEntity {

    @Column(nullable = false, unique = true, length = 160)
    private String email;

    @Column(nullable = false, length = 100)
    private String displayName;

    @Column(nullable = false)
    private String passwordHash;

    @Column(length = 20)
    private String avatarColor;

    @Column(length = 200)
    private String title;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private boolean systemAdmin = false;

    private Instant lastLoginAt;
}
