package com.astra.pm.workspace;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.astra.pm.workspace.WorkspaceDtos.*;

@Tag(name = "工作区与成员")
@RestController
@RequestMapping("/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    @GetMapping
    public ApiResponse<List<WorkspaceDto>> list() {
        return ApiResponse.ok(workspaceService.listFor(AuthContext.userId()));
    }

    @PostMapping
    public ApiResponse<WorkspaceDto> create(@Valid @RequestBody CreateWorkspaceReq req) {
        var ws = workspaceService.create(req.name(), req.description(), AuthContext.userId());
        return ApiResponse.ok(workspaceService.toDto(ws, WorkspaceRole.OWNER));
    }

    @GetMapping("/{id}")
    public ApiResponse<WorkspaceDetail> detail(@PathVariable Long id) {
        return ApiResponse.ok(workspaceService.detail(id, AuthContext.userId()));
    }

    @PutMapping("/{id}")
    public ApiResponse<WorkspaceDto> update(@PathVariable Long id, @Valid @RequestBody UpdateWorkspaceReq req) {
        return ApiResponse.ok(workspaceService.update(id, AuthContext.userId(), req));
    }

    @GetMapping("/{id}/members")
    public ApiResponse<List<MemberDto>> members(@PathVariable Long id) {
        return ApiResponse.ok(workspaceService.detail(id, AuthContext.userId()).members());
    }

    @PostMapping("/{id}/members")
    public ApiResponse<MemberDto> invite(@PathVariable Long id, @Valid @RequestBody InviteReq req) {
        return ApiResponse.ok(workspaceService.invite(id, AuthContext.userId(), req));
    }

    @PatchMapping("/{id}/members/{userId}")
    public ApiResponse<MemberDto> changeRole(@PathVariable Long id, @PathVariable Long userId,
                                             @Valid @RequestBody ChangeRoleReq req) {
        return ApiResponse.ok(workspaceService.changeRole(id, AuthContext.userId(), userId, req));
    }

    @DeleteMapping("/{id}/members/{userId}")
    public ApiResponse<Void> remove(@PathVariable Long id, @PathVariable Long userId) {
        workspaceService.removeMember(id, AuthContext.userId(), userId);
        return ApiResponse.ok();
    }
}
