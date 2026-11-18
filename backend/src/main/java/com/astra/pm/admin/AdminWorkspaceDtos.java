package com.astra.pm.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class AdminWorkspaceDtos {

    public record AdminWorkspaceDto(
            Long id,
            String name,
            String slug,
            String description,
            String color,
            Long ownerId,
            String ownerName,
            long memberCount,
            long projectCount,
            long taskCount,
            boolean archived,
            Instant createdAt
    ) {
    }

    public record CreateWorkspaceReq(
            @NotBlank(message = "工作区名称不能为空") @Size(max = 120, message = "名称过长") String name,
            @Size(max = 500, message = "描述过长") String description,
            String color,
            /** 留空则归属当前管理员 */
            Long ownerId
    ) {
    }

    public record UpdateWorkspaceReq(
            @Size(max = 120, message = "名称过长") String name,
            @Size(max = 500, message = "描述过长") String description,
            String color,
            Long ownerId,
            Boolean archived
    ) {
    }
}
