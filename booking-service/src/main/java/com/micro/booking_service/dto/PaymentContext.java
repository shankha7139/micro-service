package com.micro.booking_service.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentContext(
        UUID bookingId,
        UUID seatId,
        UUID userId,
        BigDecimal amount
) {
}
