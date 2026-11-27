package ru.tsu.bugtracker.notification.dto;

import java.time.Instant;
import java.util.UUID;

import ru.tsu.bugtracker.notification.NotificationTargetType;
import ru.tsu.bugtracker.notification.Subscription;

/**
 * Representation of a user's subscription to notification events.
 *
 * @param id         subscription identifier
 * @param targetType type of the subscribed target
 * @param targetId   identifier of the subscribed target
 * @param createdAt  creation timestamp
 */
public record SubscriptionDto(
		UUID id,
		NotificationTargetType targetType,
		UUID targetId,
		Instant createdAt
) {

	public static SubscriptionDto from(Subscription entity) {
		return new SubscriptionDto(
				entity.getId(),
				entity.getTargetType(),
				entity.getTargetId(),
				entity.getCreatedAt()
		);
	}

}
