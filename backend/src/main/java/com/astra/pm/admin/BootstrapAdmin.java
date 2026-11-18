package com.astra.pm.admin;

import com.astra.pm.user.AppUser;
import com.astra.pm.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * 内置管理员账号：自助注册关闭后，必须有一个可登录的管理员来创建其它账号。
 *
 * <p>启动时保证 {@code astra.bootstrap.admin-email} 这个账号存在且是系统管理员。
 * 已存在时只补齐权限与启用状态，<b>不会重置密码</b>，避免覆盖运维改过的口令。</p>
 *
 * <p>执行顺序排在 {@link com.astra.pm.seed.DataSeeder} 之后，避免抢先建成用户导致演示数据被跳过。</p>
 */
@Slf4j
@Component
@Order(100)
@RequiredArgsConstructor
public class BootstrapAdmin implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${astra.bootstrap.admin-email:admin@inspur.com}")
    private String adminEmail;

    @Value("${astra.bootstrap.admin-password:bsp@1&BSP@2}")
    private String adminPassword;

    @Value("${astra.bootstrap.admin-name:系统管理员}")
    private String adminName;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = adminEmail.trim().toLowerCase(Locale.ROOT);
        AppUser existing = userRepository.findByEmail(email).orElse(null);
        if (existing != null) {
            boolean changed = false;
            if (!existing.isSystemAdmin()) {
                existing.setSystemAdmin(true);
                changed = true;
            }
            if (!existing.isEnabled()) {
                existing.setEnabled(true);
                changed = true;
            }
            if (changed) {
                userRepository.save(existing);
                log.info("已把内置管理员 {} 修正为启用 + 系统管理员", email);
            }
            return;
        }
        AppUser admin = new AppUser();
        admin.setEmail(email);
        admin.setDisplayName(adminName);
        admin.setTitle("系统管理员");
        admin.setAvatarColor("#4F46E5");
        admin.setSystemAdmin(true);
        admin.setEnabled(true);
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        userRepository.save(admin);
        log.warn("已创建内置管理员账号 {}（请登录后立即修改初始密码）", email);
    }
}
