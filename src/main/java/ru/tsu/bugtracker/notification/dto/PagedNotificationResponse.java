package ru.tsu.bugtracker.notification.dto;

import java.util.List;

/**
 * Paginated notification list together with the recipient's unread counter.
 *
 * @param items         notifications on the current page
 * @param page          zero-based page index
 * @param size          requested page size
 * @param totalElements total number of notifications matching the filter
 * @param totalPages    total number of pages
 * @param unreadCount   total number of unread notifications for the recipient
 */
public record PagedNotificationResponse(
		List<NotificationItemDto> items,
		int page,
		int size,
		long totalElements,
		int totalPages,
		long unreadCount
) {
}
