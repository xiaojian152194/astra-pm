package com.astra.pm.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface AiUsageRepository extends JpaRepository<AiUsage, Long> {

    @Query("select coalesce(sum(u.promptTokens),0), coalesce(sum(u.completionTokens),0), count(u) " +
            "from AiUsage u where u.workspaceId = :wsId and u.createdAt >= :since")
    Object[] summarySince(@Param("wsId") Long workspaceId, @Param("since") Instant since);

    void deleteByWorkspaceId(Long workspaceId);
}
