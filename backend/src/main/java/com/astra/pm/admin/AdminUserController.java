package com.astra.pm.admin;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import static com.astra.pm.admin.AdminUserDtos.*;

@Tag(name = "用户管理（仅系统管理员）")
@RestController
@RequestMapping("/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @Operation(summary = "用户列表")
    @GetMapping
    public ApiResponse<PageResponse<AdminUserDto>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminUserService.page(AuthContext.userId(), keyword, page, size));
    }

    @Operation(summary = "新建账号（密码留空则自动生成并一次性返回）")
    @PostMapping
    public ApiResponse<CredentialRes> create(@Valid @RequestBody CreateUserReq req) {
        return ApiResponse.ok(adminUserService.create(AuthContext.userId(), req));
    }

    @Operation(summary = "修改用户（启停用 / 设为管理员 / 基本信息）")
    @PutMapping("/{id}")
    public ApiResponse<AdminUserDto> update(@PathVariable Long id, @Valid @RequestBody UpdateUserReq req) {
        return ApiResponse.ok(adminUserService.update(AuthContext.userId(), id, req));
    }

    @Operation(summary = "重置密码（password 留空则自动生成）")
    @PostMapping("/{id}/reset-password")
    public ApiResponse<PasswordRes> resetPassword(@PathVariable Long id,
                                                   @Valid @RequestBody(required = false) ResetPasswordReq req) {
        ResetPasswordReq body = req == null ? new ResetPasswordReq(null) : req;
        return ApiResponse.ok(adminUserService.resetPassword(AuthContext.userId(), id, body));
    }

    @Operation(summary = "删除账号（不可删除自己；系统至少保留一个管理员）")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        adminUserService.delete(AuthContext.userId(), id);
        return ApiResponse.ok();
    }
}
