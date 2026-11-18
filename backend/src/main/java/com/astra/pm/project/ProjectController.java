package com.astra.pm.project;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.astra.pm.project.ProjectDtos.*;

@Tag(name = "项目")
@RestController
@RequestMapping("/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    @Operation(summary = "项目列表（分页 + 关键词 + 状态）")
    @GetMapping
    public ApiResponse<PageResponse<ProjectDto>> list(@RequestHeader("X-Workspace-Id") Long wsId,
                                                      @RequestParam(required = false) String keyword,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(projectService.page(wsId, AuthContext.userId(), keyword, status, page, size));
    }

    @Operation(summary = "创建项目")
    @PostMapping
    public ApiResponse<ProjectDto> create(@RequestHeader("X-Workspace-Id") Long wsId,
                                          @Valid @RequestBody CreateProjectReq req) {
        return ApiResponse.ok(projectService.create(wsId, AuthContext.userId(), req));
    }

    @Operation(summary = "项目详情（含成员与统计）")
    @GetMapping("/{id}")
    public ApiResponse<ProjectDetail> detail(@RequestHeader("X-Workspace-Id") Long wsId,
                                             @PathVariable Long id) {
        return ApiResponse.ok(projectService.detail(wsId, AuthContext.userId(), id));
    }

    @Operation(summary = "更新项目")
    @PutMapping("/{id}")
    public ApiResponse<ProjectDto> update(@RequestHeader("X-Workspace-Id") Long wsId,
                                          @PathVariable Long id,
                                          @Valid @RequestBody UpdateProjectReq req) {
        return ApiResponse.ok(projectService.update(wsId, AuthContext.userId(), id, req));
    }

    @Operation(summary = "软删除项目")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@RequestHeader("X-Workspace-Id") Long wsId,
                                    @PathVariable Long id) {
        projectService.delete(wsId, AuthContext.userId(), id);
        return ApiResponse.ok();
    }

    @Operation(summary = "项目成员列表")
    @GetMapping("/{id}/members")
    public ApiResponse<List<ProjectMemberDto>> members(@RequestHeader("X-Workspace-Id") Long wsId,
                                                       @PathVariable Long id) {
        return ApiResponse.ok(projectService.members(wsId, AuthContext.userId(), id));
    }

    @Operation(summary = "添加项目成员")
    @PostMapping("/{id}/members")
    public ApiResponse<ProjectMemberDto> addMember(@RequestHeader("X-Workspace-Id") Long wsId,
                                                   @PathVariable Long id,
                                                   @Valid @RequestBody AddMemberReq req) {
        return ApiResponse.ok(projectService.addMember(wsId, AuthContext.userId(), id, req));
    }

    @Operation(summary = "移除项目成员")
    @DeleteMapping("/{id}/members/{userId}")
    public ApiResponse<Void> removeMember(@RequestHeader("X-Workspace-Id") Long wsId,
                                          @PathVariable Long id,
                                          @PathVariable Long userId) {
        projectService.removeMember(wsId, AuthContext.userId(), id, userId);
        return ApiResponse.ok();
    }
}
