package com.astra.pm.activity;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import com.astra.pm.workspace.MembershipService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "活动流")
@RestController
@RequestMapping("/activities")
@RequiredArgsConstructor
public class ActivityController {

    private final ActivityService activityService;
    private final MembershipService membershipService;

    @GetMapping
    public ApiResponse<com.astra.pm.common.PageResponse<ActivityService.ActivityDto>> list(
            @RequestHeader("X-Workspace-Id") Long workspaceId,
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        membershipService.require(workspaceId, AuthContext.userId());
        return ApiResponse.ok(activityService.page(workspaceId, projectId, page, size));
    }
}
