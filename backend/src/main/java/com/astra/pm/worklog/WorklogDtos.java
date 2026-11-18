package com.astra.pm.worklog;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class WorklogDtos {

    public record WorklogDto(Long id, Long taskId, String taskKey, String taskTitle, Long userId,
                             String userName, String userColor, double hours, LocalDate workDate,
                             String note) {
    }

    public record CreateWorklogReq(@NotNull(message = "任务不能为空") Long taskId,
                                   @NotNull(message = "工时不能为空")
                                   @DecimalMin(value = "0.01", message = "工时必须大于 0")
                                   @DecimalMax(value = "24", message = "单条工时不能超过 24 小时")
                                   BigDecimal hours,
                                   LocalDate workDate,
                                   @Size(max = 500, message = "备注过长") String note) {
    }

    public record WorkloadDto(Long userId, String userName, String userColor,
                              double hours, double estimateHours) {
    }

    public record BurndownPoint(LocalDate date, double remaining, double ideal) {
    }

    public record BurndownDto(double totalEstimate, double totalSpent, List<BurndownPoint> points) {
    }
}
