package com.astra.pm.ai;

import java.math.BigDecimal;
import java.util.List;

public final class AiBreakdownDtos {

    private AiBreakdownDtos() {
    }

    public record BreakdownRequest(Long projectId, String requirement, Integer maxTasks) {
    }

    public record Subtask(String title, Integer estimateHours) {
    }

    public record TaskItem(String title, String description, String priority,
                           BigDecimal estimateHours, List<Subtask> subtasks) {
    }

    public record BreakdownResponse(List<TaskItem> tasks) {
    }

    public record ApplyRequest(Long projectId, List<TaskItem> tasks) {
    }

    public record ApplyResponse(int created) {
    }
}
