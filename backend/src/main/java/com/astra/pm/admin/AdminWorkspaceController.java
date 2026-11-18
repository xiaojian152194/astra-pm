package com.astra.pm.admin;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.astra.pm.admin.AdminWorkspaceDtos.*;

@Tag(name = "工作区管理（仅系统管理员）")
@RestController
@RequestMapping("/admin/workspaces")
@RequiredArgsConstructor
public class AdminWorkspaceController {

    private final AdminWorkspaceService adminWorkspaceService;

    @Operation(summary = "全部工作区（跨租户，含成员/项目/任务数）")
    @GetMapping
    public ApiResponse<List<AdminWorkspaceDto>> list() {
        return ApiResponse.ok(adminWorkspaceService.list(AuthContext.userId()));
    }

    @Operation(summary = "新建工作区")
    @PostMapping
    public ApiResponse<AdminWorkspaceDto> create(@Valid @RequestBody CreateWorkspaceReq req) {
        return ApiResponse.ok(adminWorkspaceService.create(AuthContext.userId(), req));
    }

    @Operation(summary = "修改工作区（名称/描述/颜色/所有者/归档）")
    @PutMapping("/{id}")
    public ApiResponse<AdminWorkspaceDto> update(@PathVariable Long id,
                                                 @Valid @RequestBody UpdateWorkspaceReq req) {
        return ApiResponse.ok(adminWorkspaceService.update(AuthContext.userId(), id, req));
    }

    @Operation(summary = "彻底删除工作区（级联清理全部业务数据，不可恢复）")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> purge(@PathVariable Long id) {
        adminWorkspaceService.purge(AuthContext.userId(), id);
        return ApiResponse.ok();
    }
}
