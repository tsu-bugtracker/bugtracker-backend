package ru.tsu.bugtracker.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.bug.BugRepository;
import ru.tsu.bugtracker.common.exception.ConflictException;
import ru.tsu.bugtracker.common.exception.ForbiddenException;
import ru.tsu.bugtracker.mail.MailService;
import ru.tsu.bugtracker.notification.dto.CreateSubscriptionRequest;
import ru.tsu.bugtracker.notification.dto.NotificationItemDto;
import ru.tsu.bugtracker.notification.dto.SubscriptionDto;
import ru.tsu.bugtracker.project.Project;
import ru.tsu.bugtracker.project.ProjectAccessService;
import ru.tsu.bugtracker.project.ProjectRepository;
import ru.tsu.bugtracker.user.NotificationSettings;
import ru.tsu.bugtracker.user.NotificationSettingsRepository;
import ru.tsu.bugtracker.user.User;
import ru.tsu.bugtracker.user.UserRepository;
import ru.tsu.bugtracker.user.UserStatus;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

	private static final UUID PROJECT_ID = UUID.randomUUID();

	private static final UUID BUG_ID = UUID.randomUUID();

	private static final UUID OWNER_ID = UUID.randomUUID();

	private static final UUID ACTOR_ID = UUID.randomUUID();

	private static final UUID PROJECT_SUBSCRIBER_ID = UUID.randomUUID();

	private static final UUID BUG_SUBSCRIBER_ID = UUID.randomUUID();

	private static final String NOTIFICATION_QUEUE = "/queue/notifications";

	private static final String TITLE = "Bug status changed";

	private static final String MESSAGE = "Bug BUG-1 has been resolved";

	@Mock
	private NotificationRepository notificationRepository;

	@Mock
	private SubscriptionRepository subscriptionRepository;

	@Mock
	private NotificationSettingsRepository notificationSettingsRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProjectRepository projectRepository;

	@Mock
	private BugRepository bugRepository;

	@Mock
	private ProjectAccessService projectAccessService;

	@Mock
	private SimpMessagingTemplate messagingTemplate;

	@Mock
	private MailService mailService;

	@Mock
	@SuppressWarnings("unused")
	private ObjectMapper objectMapper;

	@InjectMocks
	private NotificationService notificationService;

	private User owner;

	private User actor;

	private Project project;

	private Bug bug;

	@BeforeEach
	void setUp() {
		this.owner = user(OWNER_ID, "owner@example.com");
		this.actor = user(ACTOR_ID, "actor@example.com");

		this.project = new Project();
		this.project.setId(PROJECT_ID);

		this.bug = new Bug();
		this.bug.setId(BUG_ID);
		this.bug.setProject(this.project);
	}

	@Test
	void markNotificationRead_marksOwnNotificationAsRead() {
		Notification notification = notification(OWNER_ID);
		when(this.notificationRepository.findById(notification.getId())).thenReturn(Optional.of(notification));
		when(this.notificationRepository.save(notification)).thenReturn(notification);

		NotificationItemDto result = this.notificationService
			.markNotificationRead(notification.getId(), OWNER_ID);

		assertTrue(result.read());
		assertEquals(notification.getId(), result.id());
		assertTrue(notification.isRead());
		verify(this.notificationRepository).save(notification);
	}

	@Test
	void markNotificationRead_rejectsNotificationOfAnotherUser() {
		Notification notification = notification(ACTOR_ID);
		when(this.notificationRepository.findById(notification.getId())).thenReturn(Optional.of(notification));

		assertThrows(ForbiddenException.class,
				() -> this.notificationService.markNotificationRead(notification.getId(), OWNER_ID));

		assertFalse(notification.isRead());
		verify(this.notificationRepository, never()).save(any(Notification.class));
	}

	@Test
	void createSubscription_createsSubscriptionForProjectMember() {
		CreateSubscriptionRequest request = new CreateSubscriptionRequest(NotificationTargetType.PROJECT,
				PROJECT_ID);
		when(this.userRepository.findById(OWNER_ID)).thenReturn(Optional.of(this.owner));
		when(this.subscriptionRepository.existsByUserIdAndTargetTypeAndTargetId(OWNER_ID,
				NotificationTargetType.PROJECT, PROJECT_ID))
			.thenReturn(false);
		when(this.subscriptionRepository.save(any(Subscription.class))).thenAnswer(invocation -> {
			Subscription saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			saved.setCreatedAt(Instant.now());
			return saved;
		});

		SubscriptionDto result = this.notificationService.createSubscription(OWNER_ID, request);

		assertNotNull(result.id());
		assertEquals(NotificationTargetType.PROJECT, result.targetType());
		assertEquals(PROJECT_ID, result.targetId());
		verify(this.projectAccessService).requireMember(PROJECT_ID, OWNER_ID);
		verify(this.subscriptionRepository).save(any(Subscription.class));
	}

	@Test
	void createSubscription_rejectsDuplicateSubscription() {
		CreateSubscriptionRequest request = new CreateSubscriptionRequest(NotificationTargetType.PROJECT,
				PROJECT_ID);
		when(this.userRepository.findById(OWNER_ID)).thenReturn(Optional.of(this.owner));
		when(this.subscriptionRepository.existsByUserIdAndTargetTypeAndTargetId(OWNER_ID,
				NotificationTargetType.PROJECT, PROJECT_ID))
			.thenReturn(true);

		assertThrows(ConflictException.class,
				() -> this.notificationService.createSubscription(OWNER_ID, request));

		verify(this.subscriptionRepository, never()).save(any(Subscription.class));
	}

	@Test
	void deleteSubscription_deletesOwnSubscription() {
		Subscription subscription = subscription(OWNER_ID, NotificationTargetType.PROJECT, PROJECT_ID);
		when(this.subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));

		this.notificationService.deleteSubscription(subscription.getId(), OWNER_ID);

		verify(this.subscriptionRepository).delete(subscription);
	}

	@Test
	void deleteSubscription_rejectsSubscriptionOfAnotherUser() {
		Subscription subscription = subscription(ACTOR_ID, NotificationTargetType.PROJECT, PROJECT_ID);
		when(this.subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));

		assertThrows(ForbiddenException.class,
				() -> this.notificationService.deleteSubscription(subscription.getId(), OWNER_ID));

		verify(this.subscriptionRepository, never()).delete(any(Subscription.class));
	}

	@Test
	void handleDomainEvent_deliversToDirectAndSubscribedRecipientsExcludingActor() {
		User projectSubscriber = user(PROJECT_SUBSCRIBER_ID, "project-subscriber@example.com");
		User bugSubscriber = user(BUG_SUBSCRIBER_ID, "bug-subscriber@example.com");
		// Owner is both a direct recipient and a project subscriber, so it must be deduplicated.
		when(this.subscriptionRepository.findAllByTargetTypeAndTargetId(NotificationTargetType.PROJECT,
				PROJECT_ID))
			.thenReturn(List.of(subscription(OWNER_ID, NotificationTargetType.PROJECT, PROJECT_ID),
					subscription(PROJECT_SUBSCRIBER_ID, NotificationTargetType.PROJECT, PROJECT_ID)));
		when(this.subscriptionRepository.findAllByTargetTypeAndTargetId(NotificationTargetType.BUG, BUG_ID))
			.thenReturn(List.of(subscription(BUG_SUBSCRIBER_ID, NotificationTargetType.BUG, BUG_ID)));
		when(this.userRepository.findById(OWNER_ID)).thenReturn(Optional.of(this.owner));
		when(this.userRepository.findById(PROJECT_SUBSCRIBER_ID)).thenReturn(Optional.of(projectSubscriber));
		when(this.userRepository.findById(BUG_SUBSCRIBER_ID)).thenReturn(Optional.of(bugSubscriber));
		when(this.notificationSettingsRepository.findByUserId(any(UUID.class)))
			.thenReturn(Optional.of(settings(true, true)));
		when(this.projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(this.project));
		when(this.bugRepository.findById(BUG_ID)).thenReturn(Optional.of(this.bug));
		when(this.notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
			Notification saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			saved.setCreatedAt(Instant.now());
			return saved;
		});

		NotificationDomainEvent event = new NotificationDomainEvent(NotificationEventType.BUG_STATUS_CHANGED,
				ACTOR_ID, PROJECT_ID, BUG_ID, TITLE, MESSAGE, Set.of(OWNER_ID, ACTOR_ID));

		this.notificationService.handleDomainEvent(event);

		ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
		verify(this.notificationRepository, times(3)).save(notificationCaptor.capture());
		Set<UUID> recipientIds = notificationCaptor.getAllValues()
			.stream()
			.map(notification -> notification.getRecipient().getId())
			.collect(Collectors.toSet());
		assertEquals(Set.of(OWNER_ID, PROJECT_SUBSCRIBER_ID, BUG_SUBSCRIBER_ID), recipientIds);

		Notification saved = notificationCaptor.getAllValues().getFirst();
		assertEquals(NotificationEventType.BUG_STATUS_CHANGED.name(), saved.getEventType());
		assertEquals(TITLE, saved.getTitle());
		assertEquals(MESSAGE, saved.getMessage());
		assertEquals(this.project, saved.getProject());
		assertEquals(this.bug, saved.getBug());

		verify(this.messagingTemplate).convertAndSendToUser(eq(OWNER_ID.toString()), eq(NOTIFICATION_QUEUE),
				any(NotificationItemDto.class));
		verify(this.messagingTemplate).convertAndSendToUser(eq(PROJECT_SUBSCRIBER_ID.toString()),
				eq(NOTIFICATION_QUEUE), any(NotificationItemDto.class));
		verify(this.messagingTemplate).convertAndSendToUser(eq(BUG_SUBSCRIBER_ID.toString()), eq(NOTIFICATION_QUEUE),
				any(NotificationItemDto.class));
		verify(this.messagingTemplate).convertAndSend(eq("/topic/projects/" + PROJECT_ID + "/events"),
				any(Object.class));

		verify(this.mailService).sendEmail(this.owner.getEmail(), TITLE, MESSAGE);
		verify(this.mailService).sendEmail(projectSubscriber.getEmail(), TITLE, MESSAGE);
		verify(this.mailService).sendEmail(bugSubscriber.getEmail(), TITLE, MESSAGE);
		verify(this.mailService, never()).sendEmail(eq(this.actor.getEmail()), anyString(), anyString());
	}

	@Test
	void handleDomainEvent_keepsActorAsRecipientForProjectInvited() {
		when(this.userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(this.actor));
		when(this.notificationSettingsRepository.findByUserId(ACTOR_ID))
			.thenReturn(Optional.of(settings(true, true)));
		when(this.notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
			Notification saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			saved.setCreatedAt(Instant.now());
			return saved;
		});

		NotificationDomainEvent event = new NotificationDomainEvent(NotificationEventType.PROJECT_INVITED,
				ACTOR_ID, null, null, "Project invitation", "You have been invited", Set.of(ACTOR_ID));

		this.notificationService.handleDomainEvent(event);

		verify(this.notificationRepository).save(any(Notification.class));
		verify(this.messagingTemplate).convertAndSendToUser(eq(ACTOR_ID.toString()), eq(NOTIFICATION_QUEUE),
				any(NotificationItemDto.class));
		verify(this.mailService).sendEmail(this.actor.getEmail(), "Project invitation",
				"You have been invited");
	}

	@Test
	void handleDomainEvent_doesNotSendEmailWhenEmailChannelIsDisabled() {
		when(this.userRepository.findById(OWNER_ID)).thenReturn(Optional.of(this.owner));
		when(this.notificationSettingsRepository.findByUserId(OWNER_ID))
			.thenReturn(Optional.of(settings(true, false)));
		when(this.notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
			Notification saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			saved.setCreatedAt(Instant.now());
			return saved;
		});

		NotificationDomainEvent event = new NotificationDomainEvent(NotificationEventType.BUG_ASSIGNED,
				ACTOR_ID, null, null, TITLE, MESSAGE, Set.of(OWNER_ID));

		this.notificationService.handleDomainEvent(event);

		verify(this.notificationRepository).save(any(Notification.class));
		verify(this.messagingTemplate).convertAndSendToUser(eq(OWNER_ID.toString()), eq(NOTIFICATION_QUEUE),
				any(NotificationItemDto.class));
		verify(this.mailService, never()).sendEmail(anyString(), anyString(), anyString());
	}

	@Test
	void handleDomainEvent_doesNotCreateInAppNotificationWhenInAppChannelIsDisabled() {
		when(this.userRepository.findById(OWNER_ID)).thenReturn(Optional.of(this.owner));
		when(this.notificationSettingsRepository.findByUserId(OWNER_ID))
			.thenReturn(Optional.of(settings(false, true)));

		NotificationDomainEvent event = new NotificationDomainEvent(NotificationEventType.BUG_ASSIGNED,
				ACTOR_ID, null, null, TITLE, MESSAGE, Set.of(OWNER_ID));

		this.notificationService.handleDomainEvent(event);

		verify(this.notificationRepository, never()).save(any(Notification.class));
		verify(this.messagingTemplate, never()).convertAndSendToUser(anyString(), anyString(), any(Object.class));
		verify(this.mailService).sendEmail(this.owner.getEmail(), TITLE, MESSAGE);
	}

	private Notification notification(UUID recipientId) {
		User recipient = recipientId.equals(OWNER_ID) ? this.owner : this.actor;
		Notification notification = new Notification();
		notification.setId(UUID.randomUUID());
		notification.setRecipient(recipient);
		notification.setEventType(NotificationEventType.BUG_ASSIGNED.name());
		notification.setTitle(TITLE);
		notification.setMessage(MESSAGE);
		notification.setCreatedAt(Instant.now());
		notification.setRead(false);
		return notification;
	}

	private Subscription subscription(UUID userId, NotificationTargetType targetType, UUID targetId) {
		User user = userId.equals(OWNER_ID) ? this.owner
				: userId.equals(ACTOR_ID) ? this.actor : user(userId, userId + "@example.com");
		Subscription subscription = new Subscription();
		subscription.setId(UUID.randomUUID());
		subscription.setUser(user);
		subscription.setTargetType(targetType);
		subscription.setTargetId(targetId);
		subscription.setCreatedAt(Instant.now());
		return subscription;
	}

	private NotificationSettings settings(boolean inAppEnabled, boolean emailEnabled) {
		NotificationSettings settings = new NotificationSettings();
		settings.setInAppEnabled(inAppEnabled);
		settings.setEmailEnabled(emailEnabled);
		settings.setEventsJson("{}");
		return settings;
	}

	private static User user(UUID id, String email) {
		User user = new User();
		user.setId(id);
		user.setEmail(email);
		user.setStatus(UserStatus.ACTIVE);
		return user;
	}

}
