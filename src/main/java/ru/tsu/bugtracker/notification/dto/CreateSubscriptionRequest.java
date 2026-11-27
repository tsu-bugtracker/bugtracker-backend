package ru.tsu.bugtracker.notification.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import ru.tsu.bugtracker.notification.NotificationTargetType;

/**
 * Request payload for subscribing to notification events of a target.
 *
 * @param targetType type of the target to subscribe to
 * @param targetId   identifier of the target to subscribe to
 */
public record CreateSubscriptionRequest(
		@NotNull NotificationTargetType targetType,
		@NotNull UUID targetId
) {
}
