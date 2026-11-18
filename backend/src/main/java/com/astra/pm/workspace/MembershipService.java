package com.astra.pm.workspace;

import com.astra.pm.common.ApiException;
import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 工作区级的权限闸门。
 *
 * <p>普通用户必须在该工作区有 Membership；<b>系统管理员例外</b>——他可以查看与维护
 * 任意工作区的数据（但仍然不能绕过“至少保留一个管理员”“不能删自己”这类账号级约束）。
 * 管理员没有成员记录时，这里返回一个临时的 ADMIN 角色对象，不落库。</p>
 */
@Service
@RequiredArgsConstructor
public class MembershipService {

    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;

    public Membership require(Long workspaceId, Long userId) {
        if (workspaceId == null) {
            throw ApiException.badRequest("缺少工作区上下文（X-Workspace-Id）");
        }
        Membership membership = membershipRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElse(null);
        if (membership != null) {
            return membership;
        }
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.forbidden("你不是该工作区成员"));
        if (user.isSystemAdmin()) {
            Membership virtual = new Membership();
            virtual.setWorkspaceId(workspaceId);
            virtual.setUserId(userId);
            virtual.setRole(WorkspaceRole.ADMIN);
            return virtual;
        }
        throw ApiException.forbidden("你不是该工作区成员");
    }

    public Membership requireEditable(Long workspaceId, Long userId) {
        Membership m = require(workspaceId, userId);
        if (!m.getRole().canEdit()) {
            throw ApiException.forbidden("当前角色为只读，无法修改数据");
        }
        return m;
    }

    public Membership requirePlanner(Long workspaceId, Long userId) {
        Membership m = require(workspaceId, userId);
        if (!m.getRole().canPlan()) {
            throw ApiException.forbidden("需要项目经理及以上角色");
        }
        return m;
    }

    public Membership requireManager(Long workspaceId, Long userId) {
        Membership m = require(workspaceId, userId);
        if (!m.getRole().canManage()) {
            throw ApiException.forbidden("需要工作区管理员角色");
        }
        return m;
    }

    public WorkspaceRole roleOf(Long workspaceId, Long userId) {
        return require(workspaceId, userId).getRole();
    }
}
