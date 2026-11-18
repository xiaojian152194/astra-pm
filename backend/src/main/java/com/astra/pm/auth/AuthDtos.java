package com.astra.pm.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

import com.astra.pm.user.UserDto;
import com.astra.pm.workspace.WorkspaceDtos.WorkspaceDto;

public class AuthDtos {

    public record RegisterReq(
            @NotBlank(message = "邮箱不能为空") @Email(message = "邮箱格式不正确") String email,
            @NotBlank(message = "密码不能为空") @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间") String password,
            @NotBlank(message = "昵称不能为空") @Size(max = 60, message = "昵称过长") String displayName,
            String workspaceName) {
    }

    public record LoginReq(
            @NotBlank(message = "邮箱不能为空") @Email(message = "邮箱格式不正确") String email,
            @NotBlank(message = "密码不能为空") String password) {
    }

    public record AuthRes(String token, long expiresIn, UserDto user, List<WorkspaceDto> workspaces) {
    }

    public record MeRes(UserDto user, List<WorkspaceDto> workspaces) {
    }

    public record UpdateProfileReq(@Size(max = 60) String displayName, @Size(max = 200) String title,
                                    String avatarColor) {
    }

    public record ChangePasswordReq(
            @NotBlank(message = "原密码不能为空") String oldPassword,
            @NotBlank(message = "新密码不能为空") @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间") String newPassword) {
    }
}
