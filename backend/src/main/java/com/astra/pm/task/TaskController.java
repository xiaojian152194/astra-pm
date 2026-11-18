package com.astra.pm.task;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.astra.pm.task.TaskDtos.*;

@Tag(name = "任务与看板")
@RestController
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;
    private final CommentService commentService;

    @Operation(summary = "项目内任务列表（分页 + 多条件筛选）")
    @GetMapping("/projects/{projectId}/tasks")
    public ApiResponse<PageResponse<TaskDto>> listByProject(@RequestHeader("X-Workspace-Id") Long wsId,
                                                            @PathVariable Long projectId,
                                                            @RequestParam(required = false) String status,
                                                            @RequestParam(required = false) Long assigneeId,
                                                            @RequestParam(required = false) String priority,
                                                            @RequestParam(required = false) String type,
                                                            @RequestParam(required = false) String keyword,
                                                            @RequestParam(defaultValue = "0") int page,
                                                            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(taskService.pageByProject(wsId, AuthContext.userId(), projectId, status,
                assigneeId, priority, type, keyword, page, size));
    }

    @Operation(summary = "创建任务")
    @PostMapping("/projects/{projectId}/tasks")
    public ApiResponse<TaskDto> create(@RequestHeader("X-Workspace-Id") Long wsId,
                                       @PathVariable Long projectId,
                                       @Valid @RequestBody CreateTaskReq req) {
        return ApiResponse.ok(taskService.create(wsId, AuthContext.userId(), projectId, req));
    }

    @Operation(summary = "项目看板（TODO/IN_PROGRESS/REVIEW/DONE）")
    @GetMapping("/projects/{projectId}/board")
    public ApiResponse<BoardRes> board(@RequestHeader("X-Workspace-Id") Long wsId,
                                       @PathVariable Long projectId) {
        return ApiResponse.ok(taskService.board(wsId, AuthContext.userId(), projectId));
    }

    @Operation(summary = "项目甘特数据")
    @GetMapping("/projects/{projectId}/gantt")
    public ApiResponse<GanttRes> gantt(@RequestHeader("X-Workspace-Id") Long wsId,
                                       @PathVariable Long projectId) {
        return ApiResponse.ok(taskService.gantt(wsId, AuthContext.userId(), projectId));
    }

    @Operation(summary = "跨项目任务列表（mine=true 只看我的）")
    @GetMapping("/tasks")
    public ApiResponse<PageResponse<TaskDto>> list(@RequestHeader("X-Workspace-Id") Long wsId,
                                                   @RequestParam(required = false) Long projectId,
                                                   @RequestParam(required = false) Boolean mine,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(taskService.pageCross(wsId, AuthContext.userId(), projectId, mine, status, page, size));
    }

    @Operation(summary = "任务详情（子任务/评论/附件/工时/活动）")
    @GetMapping("/tasks/{id}")
    public ApiResponse<TaskDetail> detail(@RequestHeader("X-Workspace-Id") Long wsId,
                                          @PathVariable Long id) {
        return ApiResponse.ok(taskService.detail(wsId, AuthContext.userId(), id));
    }

    @Operation(summary = "更新任务（部分字段）")
    @PutMapping("/tasks/{id}")
    public ApiResponse<TaskDto> update(@RequestHeader("X-Workspace-Id") Long wsId,
                                       @PathVariable Long id,
                                       @Valid @RequestBody UpdateTaskReq req) {
        return ApiResponse.ok(taskService.update(wsId, AuthContext.userId(), id, req));
    }

    @Operation(summary = "变更任务状态")
    @PatchMapping("/tasks/{id}/status")
    public ApiResponse<TaskDto> changeStatus(@RequestHeader("X-Workspace-Id") Long wsId,
                                             @PathVariable Long id,
                                             @Valid @RequestBody StatusReq req) {
        return ApiResponse.ok(taskService.changeStatus(wsId, AuthContext.userId(), id, req));
    }

    @Operation(summary = "看板拖拽移动")
    @PatchMapping("/tasks/{id}/move")
    public ApiResponse<TaskDto> move(@RequestHeader("X-Workspace-Id") Long wsId,
                                     @PathVariable Long id,
                                     @Valid @RequestBody MoveTaskReq req) {
        return ApiResponse.ok(taskService.move(wsId, AuthContext.userId(), id, req));
    }

    @Operation(summary = "软删除任务")
    @DeleteMapping("/tasks/{id}")
    public ApiResponse<Void> delete(@RequestHeader("X-Workspace-Id") Long wsId,
                                    @PathVariable Long id) {
        taskService.delete(wsId, AuthContext.userId(), id);
        return ApiResponse.ok();
    }

    @Operation(summary = "任务评论列表")
    @GetMapping("/tasks/{id}/comments")
    public ApiResponse<List<CommentDto>> comments(@RequestHeader("X-Workspace-Id") Long wsId,
                                                   @PathVariable Long id) {
        return ApiResponse.ok(commentService.list(wsId, AuthContext.userId(), id));
    }

    @Operation(summary = "新增评论（支持 @昵称 提及）")
    @PostMapping("/tasks/{id}/comments")
    public ApiResponse<CommentDto> addComment(@RequestHeader("X-Workspace-Id") Long wsId,
                                              @PathVariable Long id,
                                              @Valid @RequestBody CommentReq req) {
        return ApiResponse.ok(commentService.add(wsId, AuthContext.userId(), id, req));
    }
}
