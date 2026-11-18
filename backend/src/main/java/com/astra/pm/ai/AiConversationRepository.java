package com.astra.pm.ai;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiConversationRepository extends JpaRepository<AiConversation, Long> {
    List<AiConversation> findTop50ByWorkspaceIdAndUserIdOrderByUpdatedAtDesc(Long workspaceId, Long userId);

    List<AiConversation> findByUserId(Long userId);

    List<AiConversation> findByWorkspaceId(Long workspaceId);
}
