package com.astra.pm.task;

import com.astra.pm.activity.ActivityService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public class TaskDtos {

    public record LabelDto(Long id, String name, String color) {
    }

    public record TaskDto(Long id, String taskKey, Long projectId, String projectName, Long parentId,
                          String title, String description, String status, String priority, String type,
                          Long assigneeId, String assigneeName, String assigneeColor,
                          Long reporterId, String reporterName,
                          Long sprintId, Long milestoneId,
                          LocalDate startDate, LocalDate dueDate,
                          BigDecimal estimateHours, BigDecimal spentHours, Integer boardRank,
                          List<LabelDto> labels, long childCount, long commentCount,
                          Instant createdAt, Instant updatedAt, Instant completedAt) {
    }

    public record CommentDto(Long id, Long taskId, Long authorId, String authorName, String authorColor,
                             String content, boolean edited, Instant createdAt) {
    }

    public record AttachmentDto(Long id, String filename, String contentType, long size, String url,
                                Instant createdAt) {
    }

    public record WorklogDto(Long id, Long taskId, String taskKey, String taskTitle, Long userId,
                             String userName, String userColor, BigDecimal hours, LocalDate workDate,
                             String note) {
    }

    public record TaskDetail(TaskDto task, List<TaskDto> children, List<CommentDto> comments,
                             List<AttachmentDto> attachments, List<WorklogDto> worklogs,
                             List<ActivityService.ActivityDto> activities) {
    }

    public record CreateTaskReq(@NotBlank(message = "任务标题不能为空")
                                @Size(max = 300, message = "任务标题过长") String title,
                                String description,
                                String status,
                                String priority,
                                String type,
                                Long assigneeId,
                                Long parentId,
                                Long sprintId,
                                Long milestoneId,
                                LocalDate startDate,
                                LocalDate dueDate,
                                BigDecimal estimateHours,
                                List<Long> labelIds) {
    }

    public record UpdateTaskReq(@Size(max = 300, message = "任务标题过长") String title,
                                String description,
                                String status,
                                String priority,
                                String type,
                                Long assigneeId,
                                Long parentId,
                                Long sprintId,
                                Long milestoneId,
                                LocalDate startDate,
                                LocalDate dueDate,
                                BigDecimal estimateHours,
                                List<Long> labelIds,
                                Integer boardRank) {
    }

    public record StatusReq(@NotBlank(message = "状态不能为空") String status, Integer boardRank) {
    }

    public record MoveTaskReq(@NotBlank(message = "状态不能为空") String status, Integer boardRank) {
    }

    public record BoardColumn(String status, long count, List<TaskDto> tasks) {
    }

    public record BoardRes(List<BoardColumn> columns) {
    }

    public record GanttTask(Long id, String taskKey, String title, String status, String assigneeName,
                            LocalDate startDate, LocalDate dueDate, int progress) {
    }

    public record GanttMilestone(Long id, String name, LocalDate dueDate, String status) {
    }

    public record GanttRes(List<GanttTask> tasks, List<GanttMilestone> milestones) {
    }

    public record CommentReq(@NotBlank(message = "评论内容不能为空")
                              @Size(max = 20000, message = "评论内容过长") String content) {
    }

    public record CreateLabelReq(@NotBlank(message = "标签名称不能为空")
                                 @Size(max = 40, message = "标签名称过长") String name,
                                 String color) {
    }

    public record UpdateLabelReq(@Size(max = 40, message = "标签名称过长") String name, String color) {
    }
}
