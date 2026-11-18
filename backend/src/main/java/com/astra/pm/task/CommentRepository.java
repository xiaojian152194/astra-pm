package com.astra.pm.task;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CommentRepository extends JpaRepository<Comment, Long> {
    List<Comment> findByTaskIdOrderByCreatedAtAsc(Long taskId);

    long countByTaskId(Long taskId);

    void deleteByTaskId(Long taskId);

    void deleteByTaskIdIn(Collection<Long> taskIds);
}
