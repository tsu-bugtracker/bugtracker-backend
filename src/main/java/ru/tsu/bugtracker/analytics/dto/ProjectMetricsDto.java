package ru.tsu.bugtracker.analytics.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Time-based metrics for a single project over a reporting period.
 *
 * @param projectId                 project identifier
 * @param from                      start of the reporting period (inclusive)
 * @param to                        end of the reporting period (inclusive)
 * @param avgResolutionTimeHours    average time to resolve a bug, in hours
 * @param avgVerificationTimeHours  average time to verify a bug, in hours
 * @param reopenRate                share of bugs that were reopened
 * @param createdVsClosedTrend      daily created-versus-closed trend
 */
public record ProjectMetricsDto(
		UUID projectId,
		LocalDate from,
		LocalDate to,
		Double avgResolutionTimeHours,
		Double avgVerificationTimeHours,
		double reopenRate,
		List<TrendPointDto> createdVsClosedTrend
) {
}
