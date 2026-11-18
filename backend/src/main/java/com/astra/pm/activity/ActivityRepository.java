package com.astra.pm.activity;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ActivityRepository extends JpaRepository<Activity, Long> {
    Page<Activity> findByWorkspaceIdOrderByCreatedAtDesc(Long workspaceId, Pageable pageable);

    Page<Activity> findByProjectIdOrderByCreatedAtDesc(Long projectId, Pageable pageable);

    List<Activity> findTop20ByTaskIdOrderByCreatedAtDesc(Long taskId);

    void deleteByWorkspaceId(Long workspaceId);
}
