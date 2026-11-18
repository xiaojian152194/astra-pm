package com.astra.pm.worklog;

import com.astra.pm.common.ApiResponse;
import com.astra.pm.common.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

import static com.astra.pm.worklog.WorklogDtos.*;

@Tag(name = "工时")
@RestController
@RequiredArgsConstructor
public class WorklogController {

    private final WorklogService worklogService;

    @GetMapping("/projects/{projectId}/worklogs")
    public ApiResponse<List<WorklogDto>> list(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                              @PathVariable Long projectId,
                                              @RequestParam(required = false)
                                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(required = false)
                                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                              @RequestParam(required = false) Long userId) {
        return ApiResponse.ok(worklogService.list(workspaceId, projectId, AuthContext.userId(), from, to, userId));
    }

    @PostMapping("/worklogs")
    public ApiResponse<WorklogDto> create(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                          @Valid @RequestBody CreateWorklogReq req) {
        return ApiResponse.ok(worklogService.create(workspaceId, AuthContext.userId(), req));
    }

    @DeleteMapping("/worklogs/{id}")
    public ApiResponse<Void> delete(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                    @PathVariable Long id) {
        worklogService.delete(workspaceId, id, AuthContext.userId());
        return ApiResponse.ok();
    }

    @GetMapping("/projects/{projectId}/workload")
    public ApiResponse<List<WorkloadDto>> workload(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                                   @PathVariable Long projectId,
                                                   @RequestParam(required = false)
                                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam(required = false)
                                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(worklogService.workload(workspaceId, projectId, AuthContext.userId(), from, to));
    }

    @GetMapping("/projects/{projectId}/burndown")
    public ApiResponse<BurndownDto> burndown(@RequestHeader("X-Workspace-Id") Long workspaceId,
                                             @PathVariable Long projectId,
                                             @RequestParam(required = false)
                                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam(required = false)
                                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(worklogService.burndown(workspaceId, projectId, AuthContext.userId(), from, to));
    }
}
