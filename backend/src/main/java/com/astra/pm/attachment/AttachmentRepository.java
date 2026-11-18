package com.astra.pm.attachment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AttachmentRepository extends JpaRepository<Attachment, Long> {
    List<Attachment> findByTaskIdOrderByCreatedAtDesc(Long taskId);

    List<Attachment> findByProjectIdOrderByCreatedAtDesc(Long projectId);

    void deleteByTaskId(Long taskId);
}
