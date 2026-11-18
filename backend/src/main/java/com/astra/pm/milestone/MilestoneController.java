package com.astra.pm.milestone;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.astra.pm.milestone.MilestoneDtos.*;

@Tag(name = "里程碑")
@RestController
@RequiredArgsConstructor
public class MilestoneController {

    private final MilestoneService milestoneService;

    @GetMapping("/projects/{projectId}/milestones")
    public ApiResponse<List<MilestoneDto>> list(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                @PathVariable Long projectId) {
        return ApiResponse.ok(milestoneService.milestones(workspaceId, projectId, AuthContext.userId()));
    }

    @PostMapping("/projects/{projectId}/milestones")
    public ApiResponse<MilestoneDto> create(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                            @PathVariable Long projectId,
                                            @Valid @RequestBody CreateMilestoneReq req) {
        return ApiResponse.ok(milestoneService.create(workspaceId, projectId, AuthContext.userId(), req));
    }

    @PutMapping("/milestones/{id}")
    public ApiResponse<MilestoneDto> update(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                            @PathVariable Long id,
                                            @Valid @RequestBody UpdateMilestoneReq req) {
        return ApiResponse.ok(milestoneService.update(workspaceId, id, AuthContext.userId(), req));
    }

    @DeleteMapping("/milestones/{id}")
    public ApiResponse<Void> delete(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                    @PathVariable Long id) {
        milestoneService.delete(workspaceId, id, AuthContext.userId());
        return ApiResponse.ok();
    }
}
