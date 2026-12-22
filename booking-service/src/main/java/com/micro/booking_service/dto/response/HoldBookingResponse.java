package com.micro.booking_service.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record HoldBookingResponse(
        UUID bookingId,
        UUID seatId,
        String seatNumber,
        String status,
        Instant holdExpiresAt,
        BigDecimal amount
) {
}
