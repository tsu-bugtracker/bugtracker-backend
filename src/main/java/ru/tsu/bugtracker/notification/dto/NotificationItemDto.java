package ru.tsu.bugtracker.notification.dto;

import java.time.Instant;
import java.util.UUID;

import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.notification.Notification;
import ru.tsu.bugtracker.project.Project;

/**
 * Representation of a single notification shown to its recipient.
 *
 * @param id        notification identifier
 * @param eventType type of the event that produced the notification
 * @param title     notification title
 * @param message   notification body
 * @param projectId related project identifier, if any
 * @param bugId     related bug identifier, if any
 * @param read      whether the notification has been read
 * @param createdAt creation timestamp
 */
public record NotificationItemDto(
		UUID id,
		String eventType,
		String title,
		String message,
		UUID projectId,
		UUID bugId,
		boolean read,
		Instant createdAt
) {

	public static NotificationItemDto from(Notification entity) {
		Project project = entity.getProject();
		Bug bug = entity.getBug();
		return new NotificationItemDto(
				entity.getId(),
				entity.getEventType(),
				entity.getTitle(),
				entity.getMessage(),
				project != null ? project.getId() : null,
				bug != null ? bug.getId() : null,
				entity.isRead(),
				entity.getCreatedAt()
		);
	}

}
