package ru.tsu.bugtracker.analytics.dto;

/**
 * Aggregated count for a named bucket such as a status, priority, component or assignee.
 *
 * @param key   stable identifier of the bucket
 * @param label human-readable label of the bucket
 * @param count number of bugs in the bucket
 */
public record NamedCountDto(
		String key,
		String label,
		long count
) {
}
