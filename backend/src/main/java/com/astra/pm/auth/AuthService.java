package com.astra.pm.auth;

import com.astra.pm.common.ApiException;
import com.astra.pm.config.JwtService;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserDto;
import com.astra.pm.user.UserRepository;
import com.astra.pm.workspace.Workspace;
import com.astra.pm.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static com.astra.pm.auth.AuthDtos.*;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String[] PALETTE = {
            "#4F46E5", "#0EA5E9", "#10B981", "#F59E0B", "#EF4444", "#8B5CF6", "#EC4899", "#14B8A6"
    };

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final WorkspaceService workspaceService;

    @Transactional
    public AuthRes register(RegisterReq req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("该邮箱已注册，请直接登录");
        }
        AppUser user = new AppUser();
        user.setEmail(email);
        user.setDisplayName(req.displayName().trim());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setAvatarColor(PALETTE[Math.abs(email.hashCode()) % PALETTE.length]);
        user = userRepository.save(user);

        String wsName = (req.workspaceName() == null || req.workspaceName().isBlank())
                ? user.getDisplayName() + "的工作区" : req.workspaceName().trim();
        workspaceService.create(wsName, null, user.getId());

        return authRes(user);
    }

    @Transactional
    public AuthRes login(LoginReq req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        AppUser user = userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.unauthorized("邮箱或密码不正确"));
        if (!user.isEnabled()) {
            throw ApiException.forbidden("账号已被停用，请联系管理员");
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("邮箱或密码不正确");
        }
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        return authRes(user);
    }

    private AuthRes authRes(AppUser user) {
        String token = jwtService.issue(user.getId(), user.getEmail());
        return new AuthRes(token, jwtService.ttlSeconds(), UserDto.of(user),
                workspaceService.listFor(user.getId()));
    }

    @Transactional(readOnly = true)
    public MeRes me(Long userId) {
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("用户不存在"));
        return new MeRes(UserDto.of(user), workspaceService.listFor(userId));
    }

    @Transactional
    public UserDto updateProfile(Long userId, UpdateProfileReq req) {
        AppUser user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("用户不存在"));
        if (req.displayName() != null && !req.displayName().isBlank()) {
            user.setDisplayName(req.displayName().trim());
        }
        if (req.title() != null) {
            user.setTitle(req.title());
        }
        if (req.avatarColor() != null && !req.avatarColor().isBlank()) {
            user.setAvatarColor(req.avatarColor());
        }
        return UserDto.of(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordReq req) {
        AppUser user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("用户不存在"));
        if (!passwordEncoder.matches(req.oldPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("原密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public List<UserDto> searchUsers(String keyword, Long excludeUserId) {
        String kw = keyword == null ? "" : keyword.trim();
        return userRepository.findAll().stream()
                .filter(u -> !u.getId().equals(excludeUserId))
                .filter(u -> kw.isEmpty() || u.getEmail().contains(kw) || u.getDisplayName().contains(kw))
                .limit(20)
                .map(UserDto::of)
                .toList();
    }
}
