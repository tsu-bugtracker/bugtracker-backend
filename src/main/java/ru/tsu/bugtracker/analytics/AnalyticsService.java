package ru.tsu.bugtracker.analytics;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ru.tsu.bugtracker.analytics.dto.PeriodReportDto;
import ru.tsu.bugtracker.analytics.dto.ProjectDashboardDto;
import ru.tsu.bugtracker.analytics.dto.ProjectMetricsDto;
import ru.tsu.bugtracker.analytics.dto.ReportExportFormat;
import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.bug.BugHistory;
import ru.tsu.bugtracker.bug.BugHistoryRepository;
import ru.tsu.bugtracker.bug.BugRepository;
import ru.tsu.bugtracker.bug.BugStatus;
import ru.tsu.bugtracker.bug.BugSupportService;
import ru.tsu.bugtracker.common.exception.BadRequestException;
import ru.tsu.bugtracker.project.Project;
import ru.tsu.bugtracker.project.ProjectAccessService;
import ru.tsu.bugtracker.project.ProjectRole;
import ru.tsu.bugtracker.release.Release;

/**
 * Project-level analytics: current-state dashboard, time-based metrics and
 * period reports with export support. Summary (cross-project) analytics lives
 * in a separate service.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

	private static final String INVALID_METRICS_PERIOD = "'from' must not be after 'to'";

	private static final String INVALID_REPORT_PERIOD = "'from' and 'to' are required and 'from' must not be after 'to'";

	private final ProjectAccessService projectAccessService;

	private final BugRepository bugRepository;

	private final BugHistoryRepository bugHistoryRepository;

	private final BugSupportService bugSupportService;

	private final AnalyticsCalculator analyticsCalculator;

	private final ReportExportService reportExportService;

	public AnalyticsService(
			ProjectAccessService projectAccessService,
			BugRepository bugRepository,
			BugHistoryRepository bugHistoryRepository,
			BugSupportService bugSupportService,
			AnalyticsCalculator analyticsCalculator,
			ReportExportService reportExportService) {
		this.projectAccessService = projectAccessService;
		this.bugRepository = bugRepository;
		this.bugHistoryRepository = bugHistoryRepository;
		this.bugSupportService = bugSupportService;
		this.analyticsCalculator = analyticsCalculator;
		this.reportExportService = reportExportService;
	}

	/**
	 * Builds the current-state dashboard for a project.
	 *
	 * @param projectId project identifier
	 * @param userId    requesting user identifier
	 * @return dashboard aggregates
	 */
	public ProjectDashboardDto getProjectDashboard(UUID projectId, UUID userId) {
		this.projectAccessService.requireRole(projectId, userId, ProjectRole.TEAM_LEAD);

		List<Bug> bugs = this.bugRepository.findAllByProjectId(projectId);
		long totalBugs = bugs.size();
		long openBugs = bugs.stream()
			.filter(bug -> bug.getStatus() != BugStatus.CLOSED)
			.count();
		long overdueBugs = bugs.stream()
			.filter(this.bugSupportService::isOverdue)
			.count();

		return new ProjectDashboardDto(
				projectId,
				totalBugs,
				openBugs,
				overdueBugs,
				this.analyticsCalculator.countByStatus(bugs),
				this.analyticsCalculator.countByPriority(bugs),
				this.analyticsCalculator.countByComponent(bugs),
				this.analyticsCalculator.countByAssignee(bugs));
	}

	/**
	 * Calculates time-based metrics for a project over the given period.
	 *
	 * @param projectId project identifier
	 * @param userId    requesting user identifier
	 * @param from      start of the period (inclusive, may be {@code null})
	 * @param to        end of the period (inclusive, may be {@code null})
	 * @return project metrics
	 */
	public ProjectMetricsDto getProjectMetrics(UUID projectId, UUID userId, LocalDate from, LocalDate to) {
		this.projectAccessService.requireRole(projectId, userId, ProjectRole.TEAM_LEAD);

		if (from != null && to != null && from.isAfter(to)) {
			throw new BadRequestException(INVALID_METRICS_PERIOD);
		}

		Instant start = from == null ? null : this.analyticsCalculator.startOfDayUtc(from);
		Instant endExclusive = to == null ? null : this.analyticsCalculator.endOfDayExclusiveUtc(to);

		List<Bug> bugs = this.bugRepository.findAllByProjectId(projectId).stream()
			.filter(bug -> isWithin(bug.getCreatedAt(), start, endExclusive))
			.toList();
		List<BugHistory> histories =
				this.bugHistoryRepository.findAllByProjectIdOrderByCreatedAtAsc(projectId);

		return new ProjectMetricsDto(
				projectId,
				from,
				to,
				this.analyticsCalculator.averageResolutionHours(bugs),
				this.analyticsCalculator.averageVerificationHours(histories, start, endExclusive),
				this.analyticsCalculator.calculateReopenRate(bugs, histories, start, endExclusive),
				this.analyticsCalculator.buildCreatedVsClosedTrend(bugs, from, to));
	}

	/**
	 * Builds a report for a project over the given period.
	 *
	 * @param projectId   project identifier
	 * @param userId      requesting user identifier
	 * @param from        start of the period (inclusive)
	 * @param to          end of the period (inclusive)
	 * @param componentId optional component filter
	 * @param releaseId   optional release filter (target or fixed-in release)
	 * @return period report
	 */
	public PeriodReportDto getProjectPeriodReport(
			UUID projectId,
			UUID userId,
			LocalDate from,
			LocalDate to,
			UUID componentId,
			UUID releaseId) {
		Project project = this.projectAccessService.requireProject(projectId);
		this.projectAccessService.requireRole(projectId, userId, ProjectRole.TEAM_LEAD);

		if (from == null || to == null || from.isAfter(to)) {
			throw new BadRequestException(INVALID_REPORT_PERIOD);
		}

		Instant start = this.analyticsCalculator.startOfDayUtc(from);
		Instant endExclusive = this.analyticsCalculator.endOfDayExclusiveUtc(to);

		List<Bug> bugs = this.bugRepository.findAllByProjectId(projectId).stream()
			.filter(bug -> componentId == null
					|| (bug.getComponent() != null && componentId.equals(bug.getComponent().getId())))
			.filter(bug -> releaseId == null || matchesRelease(bug, releaseId))
			.filter(bug -> isWithin(bug.getCreatedAt(), start, endExclusive)
					|| isWithin(bug.getClosedAt(), start, endExclusive))
			.toList();

		long createdCount = bugs.stream()
			.filter(bug -> isWithin(bug.getCreatedAt(), start, endExclusive))
			.count();
		long closedCount = bugs.stream()
			.filter(bug -> isWithin(bug.getClosedAt(), start, endExclusive))
			.count();
		List<BugHistory> histories =
				this.bugHistoryRepository.findAllByProjectIdOrderByCreatedAtAsc(projectId);
		long reopenedCount = this.analyticsCalculator.countReopenedBugs(histories, start, endExclusive);

		return new PeriodReportDto(
				projectId,
				project.getName(),
				from,
				to,
				createdCount,
				closedCount,
				reopenedCount,
				this.analyticsCalculator.countByStatus(bugs),
				this.analyticsCalculator.countByPriority(bugs),
				bugs.stream().map(this.bugSupportService::toSummaryDto).toList());
	}

	/**
	 * Exports the period report for a project in the requested format.
	 *
	 * @param projectId   project identifier
	 * @param userId      requesting user identifier
	 * @param from        start of the period (inclusive)
	 * @param to          end of the period (inclusive)
	 * @param componentId optional component filter
	 * @param releaseId   optional release filter
	 * @param format      target export format
	 * @return serialized report
	 */
	public byte[] exportProjectReport(
			UUID projectId,
			UUID userId,
			LocalDate from,
			LocalDate to,
			UUID componentId,
			UUID releaseId,
			ReportExportFormat format) {
		PeriodReportDto report =
				getProjectPeriodReport(projectId, userId, from, to, componentId, releaseId);
		return this.reportExportService.export(report, format);
	}

	private boolean isWithin(Instant timestamp, Instant start, Instant endExclusive) {
		if (timestamp == null) {
			return false;
		}
		if (start != null && timestamp.isBefore(start)) {
			return false;
		}
		return endExclusive == null || timestamp.isBefore(endExclusive);
	}

	private boolean matchesRelease(Bug bug, UUID releaseId) {
		return matchesRelease(bug.getTargetRelease(), releaseId)
				|| matchesRelease(bug.getFixedInRelease(), releaseId);
	}

	private boolean matchesRelease(Release release, UUID releaseId) {
		return release != null && releaseId.equals(release.getId());
	}

}
