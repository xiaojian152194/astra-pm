package com.astra.pm.common;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 当前请求的登录用户。由 JwtAuthFilter 写入 SecurityContext。
 */
public final class AuthContext {

    private AuthContext() {
    }

    public static Long userId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Long id)) {
            throw ApiException.unauthorized("未登录或登录已过期");
        }
        return id;
    }
}
