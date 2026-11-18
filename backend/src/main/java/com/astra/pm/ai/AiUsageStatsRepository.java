package com.astra.pm.ai;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

/**
 * 用量统计用。刻意只用一个派生查询 + Java 侧聚合，
 * 避免依赖多列聚合返回值（Object[]）在不同 Spring Data 版本下的行为差异。
 */
public interface AiUsageStatsRepository extends JpaRepository<AiUsage, Long> {

    List<AiUsage> findByWorkspaceIdAndCreatedAtGreaterThanEqual(Long workspaceId, Instant since);
}
