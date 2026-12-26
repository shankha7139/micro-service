package com.example.notification_service.repository;


import com.example.notification_service.entity.Notification;
import com.example.notification_service.enums.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Optional<Notification> findByEventId(UUID eventId);

    boolean existsByEventId(UUID eventId);

    List<Notification> findByBookingId(UUID bookingId);

    List<Notification> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<Notification> findByStatusOrderByCreatedAtAsc(NotificationStatus status);
}
