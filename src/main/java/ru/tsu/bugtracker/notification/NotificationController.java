package ru.tsu.bugtracker.notification;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ru.tsu.bugtracker.notification.dto.CreateSubscriptionRequest;
import ru.tsu.bugtracker.notification.dto.PagedNotificationResponse;
import ru.tsu.bugtracker.notification.dto.SubscriptionDto;
import ru.tsu.bugtracker.security.AuthenticatedUser;

/**
 * Notification and subscription endpoints for the currently authenticated user.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Notifications")
public class NotificationController {

	private final NotificationService notificationService;

	public NotificationController(NotificationService notificationService) {
		this.notificationService = notificationService;
	}

	@GetMapping("/notifications")
	@Operation(summary = "List current user notifications")
	public PagedNotificationResponse listNotifications(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@RequestParam(required = false) Boolean unreadOnly,
			@RequestParam(required = false) UUID projectId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return this.notificationService.listNotifications(currentUser.id(), unreadOnly, projectId, page, size);
	}

	@PostMapping("/notifications/{notificationId}/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Mark notification as read")
	public void markNotificationRead(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@PathVariable UUID notificationId) {
		this.notificationService.markNotificationRead(notificationId, currentUser.id());
	}

	@PostMapping("/notifications/read-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Mark all notifications as read")
	public void markAllNotificationsRead(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		this.notificationService.markAllNotificationsRead(currentUser.id());
	}

	@GetMapping("/subscriptions")
	@Operation(summary = "List current user subscriptions")
	public List<SubscriptionDto> listSubscriptions(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		return this.notificationService.listSubscriptions(currentUser.id());
	}

	@PostMapping("/subscriptions")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Create subscription")
	public SubscriptionDto createSubscription(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody CreateSubscriptionRequest request) {
		return this.notificationService.createSubscription(currentUser.id(), request);
	}

	@DeleteMapping("/subscriptions/{subscriptionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Delete subscription")
	public void deleteSubscription(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@PathVariable UUID subscriptionId) {
		this.notificationService.deleteSubscription(subscriptionId, currentUser.id());
	}

}
