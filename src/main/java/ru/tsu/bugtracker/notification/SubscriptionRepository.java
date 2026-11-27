package ru.tsu.bugtracker.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {

	List<Subscription> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

	boolean existsByUserIdAndTargetTypeAndTargetId(UUID userId, NotificationTargetType targetType, UUID targetId);

	List<Subscription> findAllByTargetTypeAndTargetId(NotificationTargetType targetType, UUID targetId);

}
