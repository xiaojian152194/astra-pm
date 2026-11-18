package com.astra.pm.auth;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.user.UserDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.astra.pm.auth.AuthDtos.*;

@Tag(name = "认证")
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "注册并自动创建个人工作区")
    @PostMapping("/register")
    public ApiResponse<AuthRes> register(@Valid @RequestBody RegisterReq req) {
        return ApiResponse.ok(authService.register(req));
    }

    @Operation(summary = "登录")
    @PostMapping("/login")
    public ApiResponse<AuthRes> login(@Valid @RequestBody LoginReq req) {
        return ApiResponse.ok(authService.login(req));
    }

    @Operation(summary = "当前用户信息与可访问工作区")
    @GetMapping("/me")
    public ApiResponse<MeRes> me() {
        return ApiResponse.ok(authService.me(AuthContext.userId()));
    }

    @PutMapping("/me")
    public ApiResponse<UserDto> updateProfile(@Valid @RequestBody UpdateProfileReq req) {
        return ApiResponse.ok(authService.updateProfile(AuthContext.userId(), req));
    }

    @PostMapping("/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordReq req) {
        authService.changePassword(AuthContext.userId(), req);
        return ApiResponse.ok();
    }

    @GetMapping("/users")
    public ApiResponse<List<UserDto>> searchUsers(@RequestParam(required = false) String keyword) {
        return ApiResponse.ok(authService.searchUsers(keyword, AuthContext.userId()));
    }
}
