package ru.tsu.bugtracker.analytics.dto;

import java.time.LocalDate;

/**
 * Single point of a created-versus-closed bug trend.
 *
 * @param date         day the point belongs to
 * @param createdCount number of bugs created on that day
 * @param closedCount  number of bugs closed on that day
 */
public record TrendPointDto(
		LocalDate date,
		long createdCount,
		long closedCount
) {
}
