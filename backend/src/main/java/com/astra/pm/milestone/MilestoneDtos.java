package com.astra.pm.milestone;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public class MilestoneDtos {

    public record MilestoneDto(Long id, String name, String description, LocalDate dueDate,
                               String status, long taskCount, long doneCount) {
    }

    public record SprintDto(Long id, String name, String goal, LocalDate startDate, LocalDate endDate,
                            String status, long taskCount, long doneCount) {
    }

    public record CreateMilestoneReq(@NotBlank(message = "里程碑名称不能为空")
                                     @Size(max = 160, message = "里程碑名称过长") String name,
                                     @Size(max = 1000, message = "描述过长") String description,
                                     LocalDate dueDate,
                                     String status) {
    }

    public record UpdateMilestoneReq(@Size(max = 160, message = "里程碑名称过长") String name,
                                     @Size(max = 1000, message = "描述过长") String description,
                                     LocalDate dueDate,
                                     String status) {
    }

    public record CreateSprintReq(@NotBlank(message = "迭代名称不能为空")
                                  @Size(max = 160, message = "迭代名称过长") String name,
                                  @Size(max = 1000, message = "目标过长") String goal,
                                  LocalDate startDate,
                                  LocalDate endDate) {
    }

    public record UpdateSprintReq(@Size(max = 160, message = "迭代名称过长") String name,
                                  @Size(max = 1000, message = "目标过长") String goal,
                                  LocalDate startDate,
                                  LocalDate endDate,
                                  String status) {
    }
}
