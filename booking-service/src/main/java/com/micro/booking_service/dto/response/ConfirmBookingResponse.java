package com.micro.booking_service.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ConfirmBookingResponse(
        UUID bookingId,
        UUID seatId,
        String seatNumber,
        String status,
        Instant confirmedAt ,
        BigDecimal amount
) {}
