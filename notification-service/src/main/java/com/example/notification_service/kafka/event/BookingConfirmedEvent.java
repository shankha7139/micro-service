package com.example.notification_service.kafka.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BookingConfirmedEvent(

        UUID eventId,
        UUID bookingId,
        UUID userId,
        UUID seatId,
        String seatNumber,
        BigDecimal amount,
        Instant confirmedAt

) {
}
