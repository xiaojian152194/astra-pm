package com.astra.pm.user;

import java.time.Instant;

public record UserDto(
        Long id,
        String email,
        String displayName,
        String avatarColor,
        String title,
        boolean systemAdmin
) {
    public static UserDto of(AppUser u) {
        return new UserDto(u.getId(), u.getEmail(), u.getDisplayName(), u.getAvatarColor(), u.getTitle(), u.isSystemAdmin());
    }

    public record Profile(Long id, String email, String displayName, String avatarColor, String title,
                          boolean systemAdmin, Instant createdAt) {
        public static Profile of(AppUser u) {
            return new Profile(u.getId(), u.getEmail(), u.getDisplayName(), u.getAvatarColor(),
                    u.getTitle(), u.isSystemAdmin(), u.getCreatedAt());
        }
    }
}
