package ru.tsu.bugtracker.analytics.dto;

import java.util.UUID;

/**
 * Compact per-project analytics summary used in the global summary.
 *
 * @param projectId    project identifier
 * @param projectName  project display name
 * @param totalBugs    total number of bugs in the project
 * @param openBugs     number of bugs that are not closed
 * @param closedBugs   number of closed bugs
 * @param overdueBugs  number of open bugs past their deadline
 * @param reopenRate   share of bugs that were reopened
 */
public record ProjectAnalyticsBriefDto(
		UUID projectId,
		String projectName,
		long totalBugs,
		long openBugs,
		long closedBugs,
		long overdueBugs,
		double reopenRate
) {
}
