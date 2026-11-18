package com.astra.pm.kb;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KbBindingRepository extends JpaRepository<KbBinding, Long> {
    List<KbBinding> findByWorkspaceIdOrderByCreatedAtDesc(Long workspaceId);

    List<KbBinding> findByWorkspaceIdAndEnabledTrue(Long workspaceId);

    void deleteByWorkspaceId(Long workspaceId);
}
