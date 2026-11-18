package com.astra.pm.milestone;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface MilestoneRepository extends JpaRepository<Milestone, Long> {
    List<Milestone> findByProjectIdOrderByDueDateAsc(Long projectId);

    long countByProjectId(Long projectId);

    void deleteByProjectIdIn(Collection<Long> projectIds);
}
