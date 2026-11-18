package com.astra.pm.ai;

import java.time.LocalDate;
import java.util.List;

public final class AiInsightDtos {

    private AiInsightDtos() {
    }

    public record WeeklyReportRequest(Long projectId, LocalDate from, LocalDate to) {
    }

    public record WeeklyReportResponse(String markdown) {
    }

    public record RiskScanRequest(Long projectId) {
    }

    public record RiskItem(String level, String title, String detail, Long taskId, String suggestion) {
    }

    public record RiskScanResponse(List<RiskItem> risks) {
    }
}
