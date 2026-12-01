package ru.tsu.bugtracker.analytics.dto;

import java.util.List;
import java.util.UUID;

/**
 * Current-state dashboard aggregates for a single project.
 *
 * @param projectId   project identifier
 * @param totalBugs   total number of bugs in the project
 * @param openBugs    number of bugs that are not closed
 * @param overdueBugs number of open bugs past their deadline
 * @param byStatus    bug counts grouped by status
 * @param byPriority  bug counts grouped by priority
 * @param byComponent bug counts grouped by software component
 * @param byAssignee  bug counts grouped by assignee
 */
public record ProjectDashboardDto(
		UUID projectId,
		long totalBugs,
		long openBugs,
		long overdueBugs,
		List<NamedCountDto> byStatus,
		List<NamedCountDto> byPriority,
		List<NamedCountDto> byComponent,
		List<NamedCountDto> byAssignee
) {
}
