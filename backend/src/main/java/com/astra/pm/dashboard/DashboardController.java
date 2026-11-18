package com.astra.pm.dashboard;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "仪表盘")
@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/overview")
    public ApiResponse<DashboardService.Overview> overview(@RequestHeader("X-Workspace-Id") Long workspaceId) {
        return ApiResponse.ok(dashboardService.overview(workspaceId, AuthContext.userId()));
    }
}
