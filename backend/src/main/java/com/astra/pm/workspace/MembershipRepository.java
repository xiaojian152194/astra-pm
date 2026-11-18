package com.astra.pm.workspace;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long> {
    Optional<Membership> findByWorkspaceIdAndUserId(Long workspaceId, Long userId);

    List<Membership> findByUserId(Long userId);

    List<Membership> findByWorkspaceId(Long workspaceId);

    long countByWorkspaceId(Long workspaceId);

    void deleteByWorkspaceIdAndUserId(Long workspaceId, Long userId);

    void deleteByUserId(Long userId);

    void deleteByWorkspaceId(Long workspaceId);
}
