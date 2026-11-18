package com.astra.pm.project;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public class ProjectDtos {

    public record ProjectDto(Long id, Long workspaceId, String name, String projectKey, String description,
                             String status, String color, Long ownerId, String ownerName,
                             LocalDate startDate, LocalDate dueDate, long taskCount, long doneCount,
                             int progress, long memberCount, Instant createdAt) {
    }

    public record ProjectMemberDto(Long userId, String displayName, String email, String avatarColor,
                                   String role, long taskCount) {
    }

    public record ProjectStats(long total, long done, long inProgress, long overdue, long todo,
                               int progress, long myOpen) {
    }

    public record ProjectDetail(ProjectDto project, List<ProjectMemberDto> members, ProjectStats stats) {
    }

    public record CreateProjectReq(@NotBlank(message = "项目名称不能为空")
                                   @Size(max = 120, message = "项目名称过长") String name,
                                   @Size(max = 10, message = "项目标识过长") String projectKey,
                                   @Size(max = 2000, message = "项目描述过长") String description,
                                   String color,
                                   LocalDate startDate,
                                   LocalDate dueDate,
                                   List<Long> memberIds) {
    }

    public record UpdateProjectReq(@Size(max = 120, message = "项目名称过长") String name,
                                   @Size(max = 2000, message = "项目描述过长") String description,
                                   String status,
                                   String color,
                                   LocalDate startDate,
                                   LocalDate dueDate) {
    }

    public record AddMemberReq(@NotNull(message = "用户不能为空") Long userId,
                               String role) {
    }
}
