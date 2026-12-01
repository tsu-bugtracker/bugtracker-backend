package ru.tsu.bugtracker.notification;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, UUID>, JpaSpecificationExecutor<Notification> {

	long countByRecipientIdAndReadFalse(UUID recipientId);

	@Modifying
	@Query("update Notification n set n.read = true where n.recipient.id = :recipientId and n.read = false")
	int markAllReadByRecipientId(@Param("recipientId") UUID recipientId);

}
