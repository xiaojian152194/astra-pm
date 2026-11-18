package com.astra.pm.admin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class AdminUserDtos {

    /** 用户管理列表项（仅系统管理员可见） */
    public record AdminUserDto(
            Long id,
            String email,
            String displayName,
            String title,
            String avatarColor,
            boolean systemAdmin,
            boolean enabled,
            long workspaceCount,
            Instant lastLoginAt,
            Instant createdAt
    ) {
    }

    public record CreateUserReq(
            @NotBlank(message = "邮箱不能为空") @Email(message = "邮箱格式不正确") String email,
            @NotBlank(message = "姓名不能为空") @Size(max = 60, message = "姓名过长") String displayName,
            @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间") String password,
            @Size(max = 200) String title,
            Boolean systemAdmin,
            /** 可选：创建后直接加入某个工作区 */
            Long workspaceId,
            String role
    ) {
    }

    public record UpdateUserReq(
            @Size(max = 60) String displayName,
            @Size(max = 200) String title,
            Boolean enabled,
            Boolean systemAdmin
    ) {
    }

    public record ResetPasswordReq(
            @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间") String password
    ) {
    }

    /** 创建/重置后一次性返回的初始密码 */
    public record CredentialRes(AdminUserDto user, String initialPassword) {
    }

    public record PasswordRes(String password) {
    }
}
