package com.astra.pm.task;

import com.astra.pm.activity.ActivityService;
import com.astra.pm.common.ApiException;
import com.astra.pm.notification.NotificationService;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.Membership;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.MembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.astra.pm.task.TaskDtos.CommentDto;
import static com.astra.pm.task.TaskDtos.CommentReq;

@Service
@RequiredArgsConstructor
public class CommentService {

    /** @昵称：中文/字母/数字/下划线/点/连字符 */
    private static final Pattern MENTION = Pattern.compile("@([\\p{L}\\p{N}_.\\-]{1,40})");

    private final CommentRepository commentRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final MembershipService membershipService;
    private final ActivityService activityService;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<CommentDto> list(Long wsId, Long userId, Long taskId) {
        membershipService.require(wsId, userId);
        getTask(wsId, taskId);
        return listForTask(taskId);
    }

    /** 调用方已完成权限与任务归属校验，仅供同包内聚合详情复用 */
    List<CommentDto> listForTask(Long taskId) {
        List<Comment> comments = commentRepository.findByTaskIdOrderByCreatedAtAsc(taskId);
        if (comments.isEmpty()) {
            return List.of();
        }
        Map<Long, AppUser> authors = userRepository.findAllById(
                        comments.stream().map(Comment::getAuthorId).distinct().toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return comments.stream().map(c -> toDto(c, authors.get(c.getAuthorId()))).toList();
    }

    @Transactional
    public CommentDto add(Long wsId, Long userId, Long taskId, CommentReq req) {
        membershipService.requireEditable(wsId, userId);
        Task task = getTask(wsId, taskId);
        String content = req.content() == null ? "" : req.content().trim();
        if (content.isEmpty()) {
            throw ApiException.badRequest("评论内容不能为空");
        }
        Comment c = new Comment();
        c.setTaskId(taskId);
        c.setAuthorId(userId);
        c.setContent(content);
        c = commentRepository.save(c);

        task.setLastActivityAt(Instant.now());
        taskRepository.save(task);

        activityService.record(wsId, task.getProjectId(), taskId, userId, "COMMENT_ADDED",
                "评论了任务「" + task.getTitle() + "」", Map.<String, Object>of("commentId", c.getId()));
        notifyMentions(wsId, userId, task, content);

        return toDto(c, userRepository.findById(userId).orElse(null));
    }

    /**
     * 从正文中解析 @昵称，命中工作区成员即发通知（跳过自己）。
     */
    private void notifyMentions(Long wsId, Long actorId, Task task, String content) {
        Matcher matcher = MENTION.matcher(content);
        if (!matcher.find()) {
            return;
        }
        List<Membership> memberships = membershipRepository.findByWorkspaceId(wsId);
        if (memberships.isEmpty()) {
            return;
        }
        Map<Long, String> names = userRepository.findAllById(
                        memberships.stream().map(Membership::getUserId).toList()).stream()
                .collect(Collectors.toMap(AppUser::getId,
                        u -> u.getDisplayName() == null ? "" : u.getDisplayName()));
        Set<Long> mentioned = new LinkedHashSet<>();
        matcher.reset();
        while (matcher.find()) {
            String nickname = matcher.group(1);
            names.forEach((uid, name) -> {
                if (!name.isBlank() && name.equalsIgnoreCase(nickname) && !uid.equals(actorId)) {
                    mentioned.add(uid);
                }
            });
        }
        String body = content.length() > 120 ? content.substring(0, 120) + "…" : content;
        for (Long uid : mentioned) {
            notificationService.notify(wsId, uid, "MENTION",
                    "有人在任务「" + task.getTitle() + "」中提到了你", body,
                    "/projects/" + task.getProjectId() + "/tasks/" + task.getId());
        }
    }

    private CommentDto toDto(Comment c, AppUser author) {
        return new CommentDto(c.getId(), c.getTaskId(), c.getAuthorId(),
                author == null ? null : author.getDisplayName(),
                author == null ? null : author.getAvatarColor(),
                c.getContent(), c.isEdited(), c.getCreatedAt());
    }

    private Task getTask(Long wsId, Long taskId) {
        return taskRepository.findByIdAndWorkspaceId(taskId, wsId)
                .filter(t -> !t.isArchived())
                .orElseThrow(() -> ApiException.notFound("任务不存在"));
    }
}
