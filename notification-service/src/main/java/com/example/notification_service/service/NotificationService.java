package com.example.notification_service.service;

import com.example.notification_service.enums.NotificationChannel;
import com.example.notification_service.enums.NotificationStatus;
import com.example.notification_service.enums.NotificationType;
import com.example.notification_service.kafka.event.BookingConfirmedEvent;
import com.example.notification_service.repository.NotificationRepository;
import com.sun.nio.sctp.Association;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.notification_service.entity.Notification ;

@Service
public class NotificationService {

    public static final Logger log = LoggerFactory.getLogger(NotificationService.class) ;

    @Autowired
    private static NotificationRepository notificationRepository ;

    @Transactional
    public void sendBookingConfirmation(BookingConfirmedEvent event){
        System.out.println("Booking confirmation notification : " + event);

        Notification notification = new Notification() ;

        notification.setEventId(event.eventId());
        notification.setBookingId(event.bookingId());
        notification.setUserId(event.userId());

        notification.setNotificationType(
                NotificationType.BOOKING_CONFIRMED);

        notification.setChannel(NotificationChannel.EMAIL);

        notification.setMessage(buildMessage(event));

        notification.setStatus(NotificationStatus.PENDING);

        notification.setRetryCount(0);

        notificationRepository.saveAndFlush(notification);

        log.info(
                "Notification created | NotificationId: {} | EventId: {} | BookingId: {}",
                notification.getId(),
                event.eventId(),
                event.bookingId()
        );

    }

    private String buildMessage(BookingConfirmedEvent event) {

        return String.format(
                """
                Your SeatRush booking is confirmed!

                Booking ID: %s
                Seat Number: %s
                Amount Paid: INR %s

                Thank you for booking with SeatRush.
                """,
                event.bookingId(),
                event.seatNumber(),
                event.amount().toPlainString()
        );
    }

}
