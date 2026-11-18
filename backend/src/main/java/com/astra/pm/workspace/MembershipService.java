package com.astra.pm.workspace;

import com.astra.pm.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MembershipService {

    private final MembershipRepository membershipRepository;

    public Membership require(Long workspaceId, Long userId) {
        if (workspaceId == null) {
            throw ApiException.badRequest("缺少工作区上下文（X-Workspace-Id）");
        }
        return membershipRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> ApiException.forbidden("你不是该工作区成员"));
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
