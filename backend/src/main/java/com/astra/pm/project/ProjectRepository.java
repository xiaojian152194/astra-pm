package com.astra.pm.project;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findByWorkspaceIdAndArchivedFalseOrderByCreatedAtDesc(Long workspaceId);

    Page<Project> findByWorkspaceIdAndArchivedFalse(Long workspaceId, Pageable pageable);

    Optional<Project> findByIdAndWorkspaceId(Long id, Long workspaceId);

    boolean existsByWorkspaceIdAndProjectKey(Long workspaceId, String projectKey);

    long countByWorkspaceIdAndArchivedFalse(Long workspaceId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Project p set p.taskSeq = p.taskSeq + 1 where p.id = :id")
    int bumpTaskSeq(@Param("id") Long id);

    @Query("select p.taskSeq from Project p where p.id = :id")
    Long currentTaskSeq(@Param("id") Long id);

    List<Project> findByWorkspaceId(Long workspaceId);

    void deleteByWorkspaceId(Long workspaceId);
}
