package com.astra.pm.workspace;

import com.astra.pm.common.ApiException;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.astra.pm.workspace.WorkspaceDtos.*;

@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final MembershipService membershipService;

    @Transactional
    public Workspace create(String name, String description, Long ownerId) {
        Workspace ws = new Workspace();
        ws.setName(name.trim());
        ws.setDescription(description);
        ws.setOwnerId(ownerId);
        ws.setSlug(uniqueSlug(name));
        ws = workspaceRepository.save(ws);

        Membership m = new Membership();
        m.setWorkspaceId(ws.getId());
        m.setUserId(ownerId);
        m.setRole(WorkspaceRole.OWNER);
        membershipRepository.save(m);
        return ws;
    }

    private String uniqueSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (base.isBlank()) {
            base = "ws";
        }
        String slug = base;
        int i = 1;
        while (workspaceRepository.existsBySlug(slug)) {
            slug = base + "-" + (++i);
        }
        return slug;
    }

    @Transactional(readOnly = true)
    public List<WorkspaceDto> listFor(Long userId) {
        // 系统管理员可以看到全部工作区（跨租户可见），普通用户只能看到自己加入的
        AppUser current = userRepository.findById(userId).orElse(null);
        if (current != null && current.isSystemAdmin()) {
            return workspaceRepository.findAll().stream()
                    .filter(w -> !w.isArchived())
                    .sorted(Comparator.comparing(Workspace::getCreatedAt))
                    .map(w -> toDto(w, membershipRepository.findByWorkspaceIdAndUserId(w.getId(), userId)
                            .map(Membership::getRole)
                            .orElse(WorkspaceRole.ADMIN)))
                    .toList();
        }
        List<Membership> memberships = membershipRepository.findByUserId(userId);
        if (memberships.isEmpty()) {
            return List.of();
        }
        List<Long> ids = memberships.stream().map(Membership::getWorkspaceId).toList();
        Map<Long, Workspace> byId = workspaceRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Workspace::getId, Function.identity()));
        Map<Long, WorkspaceRole> roles = memberships.stream()
                .collect(Collectors.toMap(Membership::getWorkspaceId, Membership::getRole));
        return ids.stream()
                .map(byId::get)
                .filter(w -> w != null && !w.isArchived())
                .sorted(Comparator.comparing(Workspace::getCreatedAt))
                .map(w -> toDto(w, roles.get(w.getId())))
                .toList();
    }

    public WorkspaceDto toDto(Workspace w, WorkspaceRole role) {
        return new WorkspaceDto(w.getId(), w.getName(), w.getSlug(), w.getDescription(), w.getColor(),
                role == null ? null : role.name(), w.getOwnerId(),
                membershipRepository.countByWorkspaceId(w.getId()), w.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public WorkspaceDetail detail(Long workspaceId, Long userId) {
        membershipService.require(workspaceId, userId);
        Workspace w = getOrThrow(workspaceId);
        return new WorkspaceDetail(toDto(w, membershipService.roleOf(workspaceId, userId)), members(workspaceId));
    }

    @Transactional(readOnly = true)
    public List<MemberDto> members(Long workspaceId) {
        List<Membership> memberships = membershipRepository.findByWorkspaceId(workspaceId);
        Map<Long, AppUser> users = userRepository.findAllById(
                        memberships.stream().map(Membership::getUserId).toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return memberships.stream()
                .filter(m -> users.containsKey(m.getUserId()))
                .map(m -> {
                    AppUser u = users.get(m.getUserId());
                    return new MemberDto(u.getId(), u.getEmail(), u.getDisplayName(), u.getAvatarColor(),
                            u.getTitle(), m.getRole().name(), m.getCreatedAt());
                })
                .sorted(Comparator.comparingInt((MemberDto m) -> roleRank(m.role())).reversed()
                        .thenComparing(MemberDto::displayName))
                .toList();
    }

    private int roleRank(String role) {
        try {
            return WorkspaceRole.valueOf(role).level();
        } catch (Exception e) {
            return -1;
        }
    }

    @Transactional
    public WorkspaceDto update(Long workspaceId, Long userId, UpdateWorkspaceReq req) {
        membershipService.requireManager(workspaceId, userId);
        Workspace w = getOrThrow(workspaceId);
        if (req.name() != null && !req.name().isBlank()) {
            w.setName(req.name().trim());
        }
        if (req.description() != null) {
            w.setDescription(req.description());
        }
        if (req.color() != null) {
            w.setColor(req.color());
        }
        return toDto(workspaceRepository.save(w), membershipService.roleOf(workspaceId, userId));
    }

    @Transactional
    public MemberDto invite(Long workspaceId, Long actorId, InviteReq req) {
        membershipService.requireManager(workspaceId, actorId);
        AppUser user = userRepository.findByEmail(req.email().trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.notFound("该邮箱还没有账号，请先让系统管理员在「用户管理」中创建"));
        if (membershipRepository.findByWorkspaceIdAndUserId(workspaceId, user.getId()).isPresent()) {
            throw ApiException.conflict("该成员已在工作区中");
        }
        WorkspaceRole role = parseRole(req.role(), WorkspaceRole.MEMBER);
        if (role == WorkspaceRole.OWNER) {
            throw ApiException.badRequest("不能通过邀请授予所有者角色");
        }
        Membership m = new Membership();
        m.setWorkspaceId(workspaceId);
        m.setUserId(user.getId());
        m.setRole(role);
        membershipRepository.save(m);
        return new MemberDto(user.getId(), user.getEmail(), user.getDisplayName(), user.getAvatarColor(),
                user.getTitle(), role.name(), m.getCreatedAt());
    }

    @Transactional
    public MemberDto changeRole(Long workspaceId, Long actorId, Long targetUserId, ChangeRoleReq req) {
        Membership actor = membershipService.requireManager(workspaceId, actorId);
        Membership target = membershipRepository.findByWorkspaceIdAndUserId(workspaceId, targetUserId)
                .orElseThrow(() -> ApiException.notFound("成员不存在"));
        if (target.getRole() == WorkspaceRole.OWNER) {
            throw ApiException.badRequest("不能修改所有者的角色");
        }
        WorkspaceRole role = parseRole(req.role(), WorkspaceRole.MEMBER);
        if (role == WorkspaceRole.OWNER) {
            throw ApiException.badRequest("不能把成员提升为所有者");
        }
        if (role.level() > actor.getRole().level()) {
            throw ApiException.forbidden("不能授予高于自己的角色");
        }
        target.setRole(role);
        membershipRepository.save(target);
        AppUser u = userRepository.findById(targetUserId).orElseThrow();
        return new MemberDto(u.getId(), u.getEmail(), u.getDisplayName(), u.getAvatarColor(),
                u.getTitle(), role.name(), target.getCreatedAt());
    }

    @Transactional
    public void removeMember(Long workspaceId, Long actorId, Long targetUserId) {
        membershipService.requireManager(workspaceId, actorId);
        Workspace w = getOrThrow(workspaceId);
        if (w.getOwnerId().equals(targetUserId)) {
            throw ApiException.badRequest("不能移除工作区所有者");
        }
        membershipRepository.deleteByWorkspaceIdAndUserId(workspaceId, targetUserId);
    }

    private WorkspaceRole parseRole(String raw, WorkspaceRole fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return WorkspaceRole.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("未知角色：" + raw);
        }
    }

    public Workspace getOrThrow(Long workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> ApiException.notFound("工作区不存在"));
    }
}
