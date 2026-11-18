package com.astra.pm.setting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SettingRepository extends JpaRepository<AppSetting, Long> {
    Optional<AppSetting> findByWorkspaceIdAndSettingKey(Long workspaceId, String settingKey);

    List<AppSetting> findByWorkspaceId(Long workspaceId);
}
