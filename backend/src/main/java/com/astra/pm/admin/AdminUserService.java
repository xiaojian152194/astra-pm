package com.astra.pm.admin;

import com.astra.pm.common.ApiException;
import com.astra.pm.common.PageResponse;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.Membership;
import com.astra.pm.workspace.MembershipRepository;
import com.astra.pm.workspace.Workspace;
import com.astra.pm.workspace.WorkspaceRepository;
import com.astra.pm.workspace.WorkspaceRole;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Locale;

import static com.astra.pm.admin.AdminUserDtos.*;

/**
 * 用户管理：只有系统管理员（systemAdmin）可以创建账号、启停用、重置密码、授予管理员。
 * 自助注册已关闭，所有账号都必须从这里创建。
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final String PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String[] PALETTE = {
            "#4F46E5", "#0EA5E9", "#10B981", "#F59E0B", "#EF4444", "#8B5CF6", "#EC4899", "#14B8A6"
    };

    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final WorkspaceRepository workspaceRepository;
    private final PasswordEncoder passwordEncoder;

    /** 统一入口：校验当前登录人是不是系统管理员 */
    @Transactional(readOnly = true)
    public AppUser requireAdmin(Long actorId) {
        AppUser actor = userRepository.findById(actorId)
                .orElseThrow(() -> ApiException.unauthorized("登录状态无效"));
        if (!actor.isSystemAdmin()) {
            throw ApiException.forbidden("只有系统管理员可以管理用户");
        }
        return actor;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminUserDto> page(Long actorId, String keyword, int page, int size) {
        requireAdmin(actorId);
        var pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.ASC, "id"));
        Page<AppUser> result = (keyword == null || keyword.isBlank())
                ? userRepository.findAll(pageable)
                : userRepository.findByEmailContainingIgnoreCaseOrDisplayNameContainingIgnoreCase(
                        keyword.trim(), keyword.trim(), pageable);
        return PageResponse.of(result, u -> toDto(u,
                membershipRepository.findByUserId(u.getId()).size()));
    }

    @Transactional
    public CredentialRes create(Long actorId, CreateUserReq req) {
        requireAdmin(actorId);
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("该邮箱已存在账号");
        }
        String password = (req.password() == null || req.password().isBlank())
                ? randomPassword() : req.password();

        AppUser user = new AppUser();
        user.setEmail(email);
        user.setDisplayName(req.displayName().trim());
        user.setTitle(req.title());
        user.setAvatarColor(PALETTE[Math.abs(email.hashCode()) % PALETTE.length]);
        user.setSystemAdmin(Boolean.TRUE.equals(req.systemAdmin()));
        user.setEnabled(true);
        user.setPasswordHash(passwordEncoder.encode(password));
        user = userRepository.save(user);

        if (req.workspaceId() != null) {
            joinWorkspace(user, req.workspaceId(), parseRole(req.role(), WorkspaceRole.MEMBER));
        }
        return new CredentialRes(toDto(user, membershipRepository.findByUserId(user.getId()).size()), password);
    }

    @Transactional
    public AdminUserDto update(Long actorId, Long userId, UpdateUserReq req) {
        AppUser actor = requireAdmin(actorId);
        AppUser target = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        if (req.displayName() != null && !req.displayName().isBlank()) {
            target.setDisplayName(req.displayName().trim());
        }
        if (req.title() != null) {
            target.setTitle(req.title());
        }
        if (req.enabled() != null) {
            if (target.getId().equals(actor.getId()) && !req.enabled()) {
                throw ApiException.badRequest("不能停用自己的账号");
            }
            target.setEnabled(req.enabled());
        }
        if (req.systemAdmin() != null) {
            if (target.getId().equals(actor.getId()) && !req.systemAdmin()) {
                throw ApiException.badRequest("不能取消自己的管理员权限");
            }
            target.setSystemAdmin(req.systemAdmin());
        }
        userRepository.save(target);
        return toDto(target, membershipRepository.findByUserId(target.getId()).size());
    }

    @Transactional
    public PasswordRes resetPassword(Long actorId, Long userId, ResetPasswordReq req) {
        requireAdmin(actorId);
        AppUser target = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("用户不存在"));
        String password = (req.password() == null || req.password().isBlank())
                ? randomPassword() : req.password();
        target.setPasswordHash(passwordEncoder.encode(password));
        userRepository.save(target);
        return new PasswordRes(password);
    }

    private void joinWorkspace(AppUser user, Long workspaceId, WorkspaceRole role) {
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> ApiException.notFound("工作区不存在"));
        if (role == WorkspaceRole.OWNER) {
            throw ApiException.badRequest("不能直接授予所有者角色");
        }
        if (membershipRepository.findByWorkspaceIdAndUserId(workspace.getId(), user.getId()).isPresent()) {
            return;
        }
        Membership m = new Membership();
        m.setWorkspaceId(workspace.getId());
        m.setUserId(user.getId());
        m.setRole(role);
        membershipRepository.save(m);
    }

    private AdminUserDto toDto(AppUser u, long workspaceCount) {
        return new AdminUserDto(u.getId(), u.getEmail(), u.getDisplayName(), u.getTitle(),
                u.getAvatarColor(), u.isSystemAdmin(), u.isEnabled(), workspaceCount,
                u.getLastLoginAt(), u.getCreatedAt());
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

    private String randomPassword() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(PASSWORD_ALPHABET.charAt(RANDOM.nextInt(PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }
}
