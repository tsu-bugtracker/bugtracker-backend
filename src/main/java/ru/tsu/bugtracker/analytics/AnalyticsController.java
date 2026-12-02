package ru.tsu.bugtracker.analytics;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ru.tsu.bugtracker.analytics.dto.PeriodReportDto;
import ru.tsu.bugtracker.analytics.dto.ProjectDashboardDto;
import ru.tsu.bugtracker.analytics.dto.ProjectMetricsDto;
import ru.tsu.bugtracker.analytics.dto.ReportExportFormat;
import ru.tsu.bugtracker.analytics.dto.SummaryAnalyticsDto;
import ru.tsu.bugtracker.security.AuthenticatedUser;

/**
 * Analytics endpoints for project dashboards, metrics, reports and summaries.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Analytics")
public class AnalyticsController {

	private final AnalyticsService analyticsService;

	private final SummaryAnalyticsService summaryAnalyticsService;

	public AnalyticsController(
			AnalyticsService analyticsService,
			SummaryAnalyticsService summaryAnalyticsService) {
		this.analyticsService = analyticsService;
		this.summaryAnalyticsService = summaryAnalyticsService;
	}

	@GetMapping("/projects/{projectId}/dashboard")
	@Operation(summary = "Get project dashboard")
	public ProjectDashboardDto getProjectDashboard(
			@PathVariable UUID projectId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		return this.analyticsService.getProjectDashboard(projectId, currentUser.id());
	}

	@GetMapping("/projects/{projectId}/metrics")
	@Operation(summary = "Get project metrics")
	public ProjectMetricsDto getProjectMetrics(
			@PathVariable UUID projectId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to) {
		return this.analyticsService.getProjectMetrics(projectId, currentUser.id(), from, to);
	}

	@GetMapping("/projects/{projectId}/reports")
	@Operation(summary = "Get project period report")
	public PeriodReportDto getProjectPeriodReport(
			@PathVariable UUID projectId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@RequestParam LocalDate from,
			@RequestParam LocalDate to,
			@RequestParam(required = false) UUID componentId,
			@RequestParam(required = false) UUID releaseId) {
		return this.analyticsService.getProjectPeriodReport(
				projectId, currentUser.id(), from, to, componentId, releaseId);
	}

	@GetMapping("/projects/{projectId}/reports/export")
	@Operation(summary = "Export project period report")
	public ResponseEntity<byte[]> exportProjectReport(
			@PathVariable UUID projectId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@RequestParam LocalDate from,
			@RequestParam LocalDate to,
			@RequestParam(required = false) UUID componentId,
			@RequestParam(required = false) UUID releaseId,
			@RequestParam ReportExportFormat format) {
		byte[] content = this.analyticsService.exportProjectReport(
				projectId, currentUser.id(), from, to, componentId, releaseId, format);
		String filename = "project-report." + format.name().toLowerCase();
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"" + filename + "\"")
				.contentType(contentType(format))
				.body(content);
	}

	@GetMapping("/analytics/summary")
	@Operation(summary = "Get summary analytics")
	public SummaryAnalyticsDto getSummaryAnalytics(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@RequestParam(required = false) UUID projectId,
			@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to) {
		return this.summaryAnalyticsService.getSummaryAnalytics(
				currentUser.id(), currentUser.admin(), projectId, from, to);
	}

	private static MediaType contentType(ReportExportFormat format) {
		return switch (format) {
			case CSV -> MediaType.parseMediaType("text/csv; charset=UTF-8");
			case PDF -> MediaType.APPLICATION_PDF;
			case JSON -> MediaType.APPLICATION_JSON;
		};
	}

}
