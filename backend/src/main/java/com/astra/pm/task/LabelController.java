package com.astra.pm.task;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.astra.pm.task.TaskDtos.*;

@Tag(name = "标签")
@RestController
@RequestMapping("/labels")
@RequiredArgsConstructor
public class LabelController {

    private final TaskService taskService;

    @Operation(summary = "标签列表（按工作区隔离）")
    @GetMapping
    public ApiResponse<List<LabelDto>> list(@RequestHeader("X-Workspace-Id") Long wsId) {
        return ApiResponse.ok(taskService.labels(wsId, AuthContext.userId()));
    }

    @Operation(summary = "创建标签")
    @PostMapping
    public ApiResponse<LabelDto> create(@RequestHeader("X-Workspace-Id") Long wsId,
                                        @Valid @RequestBody CreateLabelReq req) {
        return ApiResponse.ok(taskService.createLabel(wsId, AuthContext.userId(), req));
    }

    @Operation(summary = "更新标签")
    @PutMapping("/{id}")
    public ApiResponse<LabelDto> update(@RequestHeader("X-Workspace-Id") Long wsId,
                                        @PathVariable Long id,
                                        @Valid @RequestBody UpdateLabelReq req) {
        return ApiResponse.ok(taskService.updateLabel(wsId, AuthContext.userId(), id, req));
    }

    @Operation(summary = "删除标签")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@RequestHeader("X-Workspace-Id") Long wsId,
                                    @PathVariable Long id) {
        taskService.deleteLabel(wsId, AuthContext.userId(), id);
        return ApiResponse.ok();
    }
}
