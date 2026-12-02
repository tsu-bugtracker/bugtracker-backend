package ru.tsu.bugtracker.analytics.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import ru.tsu.bugtracker.bug.dto.BugSummaryDto;

/**
 * Report for a single project over a reporting period.
 *
 * @param projectId       project identifier
 * @param projectName     project display name
 * @param from            start of the reporting period (inclusive)
 * @param to              end of the reporting period (inclusive)
 * @param createdCount    number of bugs created in the period
 * @param closedCount     number of bugs closed in the period
 * @param reopenedCount   number of bugs reopened in the period
 * @param byStatus        bug counts grouped by status
 * @param byPriority      bug counts grouped by priority
 * @param bugs            bugs included in the report
 */
public record PeriodReportDto(
		UUID projectId,
		String projectName,
		LocalDate from,
		LocalDate to,
		long createdCount,
		long closedCount,
		long reopenedCount,
		List<NamedCountDto> byStatus,
		List<NamedCountDto> byPriority,
		List<BugSummaryDto> bugs
) {
}
