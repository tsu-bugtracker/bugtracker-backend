package ru.tsu.bugtracker.notification;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.criteria.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.bug.BugRepository;
import ru.tsu.bugtracker.common.exception.ConflictException;
import ru.tsu.bugtracker.common.exception.ForbiddenException;
import ru.tsu.bugtracker.common.exception.NotFoundException;
import ru.tsu.bugtracker.mail.MailService;
import ru.tsu.bugtracker.notification.dto.CreateSubscriptionRequest;
import ru.tsu.bugtracker.notification.dto.NotificationItemDto;
import ru.tsu.bugtracker.notification.dto.PagedNotificationResponse;
import ru.tsu.bugtracker.notification.dto.SubscriptionDto;
import ru.tsu.bugtracker.project.ProjectAccessService;
import ru.tsu.bugtracker.project.ProjectRepository;
import ru.tsu.bugtracker.user.NotificationSettings;
import ru.tsu.bugtracker.user.NotificationSettingsRepository;
import ru.tsu.bugtracker.user.User;
import ru.tsu.bugtracker.user.UserRepository;
import ru.tsu.bugtracker.user.UserStatus;
import ru.tsu.bugtracker.user.dto.NotificationChannelConfigDto;
import ru.tsu.bugtracker.user.dto.NotificationEventsConfigDto;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Manages in-app notifications and subscriptions and dispatches notification domain events.
 */
@Service
@Transactional
public class NotificationService {

	private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

	private static final String USER_NOT_FOUND = "User not found";

	private static final String BUG_NOT_FOUND = "Bug not found";

	private static final String NOTIFICATION_NOT_FOUND = "Notification not found";

	private static final String SUBSCRIPTION_NOT_FOUND = "Subscription not found";

	private static final String SUBSCRIPTION_EXISTS = "Subscription already exists";

	private static final String EMPTY_EVENTS_JSON = "{}";

	private static final int MAX_PAGE_SIZE = 100;

	private final NotificationRepository notificationRepository;

	private final SubscriptionRepository subscriptionRepository;

	private final NotificationSettingsRepository notificationSettingsRepository;

	private final UserRepository userRepository;

	private final ProjectRepository projectRepository;

	private final BugRepository bugRepository;

	private final ProjectAccessService projectAccessService;

	private final SimpMessagingTemplate messagingTemplate;

	private final MailService mailService;

	private final ObjectMapper objectMapper;

	public NotificationService(NotificationRepository notificationRepository,
			SubscriptionRepository subscriptionRepository,
			NotificationSettingsRepository notificationSettingsRepository,
			UserRepository userRepository,
			ProjectRepository projectRepository,
			BugRepository bugRepository,
			ProjectAccessService projectAccessService,
			SimpMessagingTemplate messagingTemplate,
			MailService mailService,
			ObjectMapper objectMapper) {
		this.notificationRepository = notificationRepository;
		this.subscriptionRepository = subscriptionRepository;
		this.notificationSettingsRepository = notificationSettingsRepository;
		this.userRepository = userRepository;
		this.projectRepository = projectRepository;
		this.bugRepository = bugRepository;
		this.projectAccessService = projectAccessService;
		this.messagingTemplate = messagingTemplate;
		this.mailService = mailService;
		this.objectMapper = objectMapper;
	}

	/**
	 * Returns a page of notifications of the current user, optionally filtered by read state and
	 * project.
	 *
	 * @param userId    current user identifier
	 * @param unreadOnly when {@code true}, only unread notifications are returned
	 * @param projectId optional project filter
	 * @param page      zero-based page index
	 * @param size      requested page size
	 * @return page of notifications together with the total unread counter
	 */
	@Transactional(readOnly = true)
	public PagedNotificationResponse listNotifications(UUID userId, Boolean unreadOnly, UUID projectId,
			int page, int size) {
		Specification<Notification> specification = (root, _, criteriaBuilder) -> {
			List<Predicate> predicates = new ArrayList<>();
			predicates.add(criteriaBuilder.equal(root.get("recipient").get("id"), userId));
			if (Boolean.TRUE.equals(unreadOnly)) {
				predicates.add(criteriaBuilder.equal(root.get("read"), false));
			}
			if (projectId != null) {
				predicates.add(criteriaBuilder.equal(root.get("project").get("id"), projectId));
			}
			return criteriaBuilder.and(predicates.toArray(Predicate[]::new));
		};

		Pageable pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
				Sort.by(Sort.Direction.DESC, "createdAt"));
		Page<Notification> notifications = this.notificationRepository.findAll(specification, pageable);

		long unreadCount = this.notificationRepository.countByRecipientIdAndReadFalse(userId);
		List<NotificationItemDto> items = notifications.getContent()
			.stream()
			.map(NotificationItemDto::from)
			.toList();
		return new PagedNotificationResponse(
				items,
				notifications.getNumber(),
				notifications.getSize(),
				notifications.getTotalElements(),
				notifications.getTotalPages(),
				unreadCount
		);
	}

	/**
	 * Marks a single notification as read.
	 *
	 * @param notificationId notification identifier
	 * @param userId         current user identifier
	 * @return updated notification
	 * @throws NotFoundException  when the notification does not exist
	 * @throws ForbiddenException when the notification belongs to another user
	 */
	public NotificationItemDto markNotificationRead(UUID notificationId, UUID userId) {
		Notification notification = this.notificationRepository.findById(notificationId)
			.orElseThrow(() -> new NotFoundException(NOTIFICATION_NOT_FOUND));
		if (!notification.getRecipient().getId().equals(userId)) {
			throw new ForbiddenException("Access to notification denied");
		}
		notification.setRead(true);
		return NotificationItemDto.from(this.notificationRepository.save(notification));
	}

	/**
	 * Marks all notifications of the current user as read.
	 *
	 * @param userId current user identifier
	 * @return number of updated notifications
	 */
	public int markAllNotificationsRead(UUID userId) {
		return this.notificationRepository.markAllReadByRecipientId(userId);
	}

	/**
	 * Returns subscriptions of the current user ordered from newest to oldest.
	 *
	 * @param userId current user identifier
	 * @return user subscriptions
	 */
	@Transactional(readOnly = true)
	public List<SubscriptionDto> listSubscriptions(UUID userId) {
		return this.subscriptionRepository.findAllByUserIdOrderByCreatedAtDesc(userId)
			.stream()
			.map(SubscriptionDto::from)
			.toList();
	}

	/**
	 * Subscribes the current user to a project or a bug.
	 *
	 * @param userId current user identifier
	 * @param request subscription target
	 * @return created subscription
	 * @throws NotFoundException  when the user, project or bug does not exist
	 * @throws ForbiddenException when the user is not a member of the related project
	 * @throws ConflictException  when the subscription already exists
	 */
	public SubscriptionDto createSubscription(UUID userId, CreateSubscriptionRequest request) {
		User user = this.userRepository.findById(userId)
			.orElseThrow(() -> new NotFoundException(USER_NOT_FOUND));

		if (request.targetType() == NotificationTargetType.PROJECT) {
			this.projectAccessService.requireMember(request.targetId(), userId);
		}
		else if (request.targetType() == NotificationTargetType.BUG) {
			Bug bug = this.bugRepository.findById(request.targetId())
				.orElseThrow(() -> new NotFoundException(BUG_NOT_FOUND));
			this.projectAccessService.requireMember(bug.getProject().getId(), userId);
		}

		if (this.subscriptionRepository.existsByUserIdAndTargetTypeAndTargetId(
				userId, request.targetType(), request.targetId())) {
			throw new ConflictException(SUBSCRIPTION_EXISTS);
		}

		Subscription subscription = new Subscription();
		subscription.setUser(user);
		subscription.setTargetType(request.targetType());
		subscription.setTargetId(request.targetId());
		return SubscriptionDto.from(this.subscriptionRepository.save(subscription));
	}

	/**
	 * Removes a subscription owned by the current user.
	 *
	 * @param subscriptionId subscription identifier
	 * @param userId         current user identifier
	 * @throws NotFoundException  when the subscription does not exist
	 * @throws ForbiddenException when the subscription belongs to another user
	 */
	public void deleteSubscription(UUID subscriptionId, UUID userId) {
		Subscription subscription = this.subscriptionRepository.findById(subscriptionId)
			.orElseThrow(() -> new NotFoundException(SUBSCRIPTION_NOT_FOUND));
		if (!subscription.getUser().getId().equals(userId)) {
			throw new ForbiddenException("Access to subscription denied");
		}
		this.subscriptionRepository.delete(subscription);
	}

	/**
	 * Delivers a domain event to direct recipients and to project and bug subscribers, using the
	 * channels enabled in each recipient's notification settings.
	 *
	 * @param event domain event to deliver
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void handleDomainEvent(NotificationDomainEvent event) {
		Set<UUID> recipients = new LinkedHashSet<>();
		if (event.directRecipientIds() != null) {
			recipients.addAll(event.directRecipientIds());
		}
		if (event.projectId() != null) {
			this.subscriptionRepository
				.findAllByTargetTypeAndTargetId(NotificationTargetType.PROJECT, event.projectId())
				.stream()
				.map(subscription -> subscription.getUser().getId())
				.forEach(recipients::add);
		}
		if (event.bugId() != null) {
			this.subscriptionRepository
				.findAllByTargetTypeAndTargetId(NotificationTargetType.BUG, event.bugId())
				.stream()
				.map(subscription -> subscription.getUser().getId())
				.forEach(recipients::add);
		}
		if (event.type() != NotificationEventType.PROJECT_INVITED) {
			recipients.remove(event.actorId());
		}

		if (event.projectId() != null) {
			this.messagingTemplate.convertAndSend(
					"/topic/projects/" + event.projectId() + "/events",
					(Object) Map.of(
							"eventType", event.type().name(),
							"title", event.title(),
							"message", event.message(),
							"projectId", event.projectId().toString(),
							"bugId", event.bugId() != null ? event.bugId().toString() : ""
					));
		}

		for (UUID recipientId : recipients) {
			User recipient = this.userRepository.findById(recipientId).orElse(null);
			if (recipient == null || recipient.getStatus() != UserStatus.ACTIVE) {
				continue;
			}

			NotificationSettings settings = this.notificationSettingsRepository.findByUserId(recipientId)
				.orElseGet(this::defaultSettings);
			NotificationChannelConfigDto channel = resolveChannel(settings, event.type());
			boolean inApp = settings.isInAppEnabled() && channel.inApp();
			boolean email = settings.isEmailEnabled() && channel.email();

			if (inApp) {
				Notification notification = new Notification();
				notification.setRecipient(recipient);
				notification.setEventType(event.type().name());
				notification.setTitle(event.title());
				notification.setMessage(event.message());
				notification.setProject(event.projectId() != null
						? this.projectRepository.findById(event.projectId()).orElse(null)
						: null);
				notification.setBug(event.bugId() != null
						? this.bugRepository.findById(event.bugId()).orElse(null)
						: null);
				Notification saved = this.notificationRepository.save(notification);
				this.messagingTemplate.convertAndSendToUser(recipientId.toString(), "/queue/notifications",
						NotificationItemDto.from(saved));
			}

			if (email) {
				this.mailService.sendEmail(recipient.getEmail(), event.title(), event.message());
			}
		}
	}

	private NotificationSettings defaultSettings() {
		NotificationSettings settings = new NotificationSettings();
		settings.setInAppEnabled(true);
		settings.setEmailEnabled(true);
		settings.setEventsJson(EMPTY_EVENTS_JSON);
		return settings;
	}

	private NotificationChannelConfigDto resolveChannel(NotificationSettings settings,
			NotificationEventType type) {
		NotificationEventsConfigDto events = deserializeEvents(settings.getEventsJson());
		return switch (type) {
			case BUG_CREATED -> events.bugCreated();
			case BUG_ASSIGNED -> events.bugAssigned();
			case BUG_STATUS_CHANGED -> events.bugStatusChanged();
			case BUG_COMMENTED -> events.bugCommented();
			case PROJECT_INVITED -> events.projectInvited();
			case RELEASE_PUBLISHED -> events.releasePublished();
		};
	}

	private NotificationEventsConfigDto deserializeEvents(String eventsJson) {
		NotificationEventsConfigDto defaults = NotificationEventsConfigDto.defaults();
		if (eventsJson == null || eventsJson.isBlank()) {
			return defaults;
		}
		try {
			NotificationEventsConfigDto events = this.objectMapper
				.readValue(eventsJson, NotificationEventsConfigDto.class);
			return events != null ? withDefaults(events, defaults) : defaults;
		}
		catch (JacksonException ex) {
			log.warn("Failed to read notification settings, using defaults", ex);
			return defaults;
		}
	}

	private NotificationEventsConfigDto withDefaults(NotificationEventsConfigDto events,
			NotificationEventsConfigDto defaults) {
		return new NotificationEventsConfigDto(
				events.bugCreated() != null ? events.bugCreated() : defaults.bugCreated(),
				events.bugAssigned() != null ? events.bugAssigned() : defaults.bugAssigned(),
				events.bugStatusChanged() != null ? events.bugStatusChanged() : defaults.bugStatusChanged(),
				events.bugCommented() != null ? events.bugCommented() : defaults.bugCommented(),
				events.mention() != null ? events.mention() : defaults.mention(),
				events.projectInvited() != null ? events.projectInvited() : defaults.projectInvited(),
				events.releasePublished() != null ? events.releasePublished() : defaults.releasePublished()
		);
	}

}
