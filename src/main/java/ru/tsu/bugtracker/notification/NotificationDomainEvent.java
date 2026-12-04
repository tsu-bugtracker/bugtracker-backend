package ru.tsu.bugtracker.notification;

import java.util.Set;
import java.util.UUID;

/**
 * Describes a domain event that should be delivered to interested users.
 *
 * @param type              kind of the event
 * @param actorId           user who triggered the event
 * @param projectId         related project, if any
 * @param bugId             related bug, if any
 * @param title             notification title
 * @param message           notification message
 * @param directRecipientIds users that must receive the notification regardless of subscriptions
 */
public record NotificationDomainEvent(
		NotificationEventType type,
		UUID actorId,
		UUID projectId,
		UUID bugId,
		String title,
		String message,
		Set<UUID> directRecipientIds
) {
}
