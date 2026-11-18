package com.astra.pm.activity;

import com.astra.pm.common.PageResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ActivityService {

    private final ActivityRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional
    public void record(Long workspaceId, Long projectId, Long taskId, Long actorId,
                       String type, String summary, Map<String, Object> payload) {
        Activity a = new Activity();
        a.setWorkspaceId(workspaceId);
        a.setProjectId(projectId);
        a.setTaskId(taskId);
        a.setActorId(actorId);
        a.setType(type);
        a.setSummary(summary);
        if (payload != null) {
            try {
                a.setPayload(objectMapper.writeValueAsString(payload));
            } catch (JsonProcessingException ignored) {
                // 记录活动失败不应阻断主流程
            }
        }
        repository.save(a);
    }

    @Transactional(readOnly = true)
    public PageResponse<ActivityDto> page(Long workspaceId, Long projectId, int page, int size) {
        var pageable = PageRequest.of(page, Math.min(size, 100));
        var result = projectId == null
                ? repository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId, pageable)
                : repository.findByProjectIdOrderByCreatedAtDesc(projectId, pageable);
        return PageResponse.of(result, a -> new ActivityDto(a.getId(), a.getType(), a.getSummary(),
                a.getActorId(), a.getProjectId(), a.getTaskId(), a.getPayload(), a.getCreatedAt()));
    }

    @Transactional(readOnly = true)
    public List<ActivityDto> recentForTask(Long taskId) {
        return repository.findTop20ByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .map(a -> new ActivityDto(a.getId(), a.getType(), a.getSummary(), a.getActorId(),
                        a.getProjectId(), a.getTaskId(), a.getPayload(), a.getCreatedAt()))
                .toList();
    }

    public record ActivityDto(Long id, String type, String summary, Long actorId, Long projectId,
                              Long taskId, String payload, java.time.Instant createdAt) {
    }
}
