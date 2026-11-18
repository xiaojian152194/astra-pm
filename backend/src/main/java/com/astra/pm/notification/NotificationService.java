package com.astra.pm.notification;

import com.astra.pm.common.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repository;
    private final WebhookSender webhookSender;

    @Transactional
    public void notify(Long workspaceId, Long userId, String type, String title, String body, String link) {
        if (userId == null) {
            return;
        }
        Notification n = new Notification();
        n.setWorkspaceId(workspaceId);
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setBody(body);
        n.setLink(link);
        repository.save(n);
        webhookSender.sendAsync(type, title, body, link);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationDto> page(Long userId, int page, int size) {
        var result = repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, Math.min(size, 100)));
        return PageResponse.of(result, n -> new NotificationDto(n.getId(), n.getWorkspaceId(), n.getType(),
                n.getTitle(), n.getBody(), n.getLink(), n.isRead(), n.getCreatedAt()));
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return repository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public void markRead(Long userId, Long id) {
        repository.findById(id).filter(n -> n.getUserId().equals(userId)).ifPresent(n -> {
            n.setRead(true);
            repository.save(n);
        });
    }

    @Transactional
    public int markAllRead(Long userId) {
        return repository.markAllRead(userId);
    }

    public record NotificationDto(Long id, Long workspaceId, String type, String title, String body,
                                  String link, boolean read, java.time.Instant createdAt) {
    }
}
