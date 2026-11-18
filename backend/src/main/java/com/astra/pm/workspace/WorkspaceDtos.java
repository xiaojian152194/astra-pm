package com.astra.pm.workspace;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public class WorkspaceDtos {

    public record WorkspaceDto(Long id, String name, String slug, String description, String color,
                               String role, Long ownerId, long memberCount, Instant createdAt) {
    }

    public record CreateWorkspaceReq(@NotBlank(message = "工作区名称不能为空")
                                     @Size(max = 120, message = "名称过长") String name,
                                     @Size(max = 500, message = "描述过长") String description) {
    }

    public record UpdateWorkspaceReq(@Size(max = 120) String name,
                                     @Size(max = 500) String description,
                                     String color) {
    }

    public record MemberDto(Long userId, String email, String displayName, String avatarColor,
                            String title, String role, Instant joinedAt) {
    }

    public record InviteReq(@NotBlank(message = "邮箱不能为空") @Email(message = "邮箱格式不正确") String email,
                            String role) {
    }

    public record ChangeRoleReq(@NotBlank(message = "角色不能为空") String role) {
    }

    public record WorkspaceDetail(WorkspaceDto workspace, List<MemberDto> members) {
    }
}
