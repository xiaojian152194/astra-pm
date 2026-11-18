package com.astra.pm.milestone;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SprintRepository extends JpaRepository<Sprint, Long> {
    List<Sprint> findByProjectIdOrderByStartDateDesc(Long projectId);

    Optional<Sprint> findByProjectIdAndStatus(Long projectId, String status);

    long countByProjectId(Long projectId);

    void deleteByProjectIdIn(Collection<Long> projectIds);
}
