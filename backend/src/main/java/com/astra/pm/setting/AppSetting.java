package com.astra.pm.setting;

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
@Table(name = "app_setting", uniqueConstraints = @UniqueConstraint(columnNames = {"workspaceId", "settingKey"}))
public class AppSetting extends BaseEntity {

    /** null 表示全局配置 */
    private Long workspaceId;

    @Column(nullable = false, length = 80)
    private String settingKey;

    @Column(length = 4000)
    private String settingValue;
}
