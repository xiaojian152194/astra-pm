package com.astra.pm.milestone;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.astra.pm.milestone.MilestoneDtos.*;

@Tag(name = "迭代")
@RestController
@RequiredArgsConstructor
public class SprintController {

    private final MilestoneService milestoneService;

    @GetMapping("/projects/{projectId}/sprints")
    public ApiResponse<List<SprintDto>> list(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                             @PathVariable Long projectId) {
        return ApiResponse.ok(milestoneService.sprints(workspaceId, projectId, AuthContext.userId()));
    }

    @PostMapping("/projects/{projectId}/sprints")
    public ApiResponse<SprintDto> create(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                         @PathVariable Long projectId,
                                         @Valid @RequestBody CreateSprintReq req) {
        return ApiResponse.ok(milestoneService.create(workspaceId, projectId, AuthContext.userId(), req));
    }

    @PutMapping("/sprints/{id}")
    public ApiResponse<SprintDto> update(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                         @PathVariable Long id,
                                         @Valid @RequestBody UpdateSprintReq req) {
        return ApiResponse.ok(milestoneService.update(workspaceId, id, AuthContext.userId(), req));
    }

    @PostMapping("/sprints/{id}/start")
    public ApiResponse<SprintDto> start(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                        @PathVariable Long id) {
        return ApiResponse.ok(milestoneService.start(workspaceId, id, AuthContext.userId()));
    }

    @PostMapping("/sprints/{id}/complete")
    public ApiResponse<SprintDto> complete(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                           @PathVariable Long id) {
        return ApiResponse.ok(milestoneService.complete(workspaceId, id, AuthContext.userId()));
    }
}
