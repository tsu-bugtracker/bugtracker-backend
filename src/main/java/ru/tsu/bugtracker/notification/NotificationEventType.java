package ru.tsu.bugtracker.notification;

/**
 * Domain events that can produce user notifications.
 */
public enum NotificationEventType {

	BUG_CREATED,

	BUG_ASSIGNED,

	BUG_STATUS_CHANGED,

	BUG_COMMENTED,

	PROJECT_INVITED,

	RELEASE_PUBLISHED

}
