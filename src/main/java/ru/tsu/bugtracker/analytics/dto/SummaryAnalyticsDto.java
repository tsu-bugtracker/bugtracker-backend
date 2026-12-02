package ru.tsu.bugtracker.analytics.dto;

import java.util.List;

/**
 * Cross-project analytics summary.
 *
 * @param totalProjects            total number of projects
 * @param totalBugs                total number of bugs across all projects
 * @param openBugs                 number of bugs that are not closed
 * @param closedBugs               number of closed bugs
 * @param overdueBugs              number of open bugs past their deadline
 * @param avgResolutionTimeHours   average bug resolution time across all projects, in hours
 * @param projects                 per-project analytics summaries
 */
public record SummaryAnalyticsDto(
		long totalProjects,
		long totalBugs,
		long openBugs,
		long closedBugs,
		long overdueBugs,
		Double avgResolutionTimeHours,
		List<ProjectAnalyticsBriefDto> projects
) {
}
