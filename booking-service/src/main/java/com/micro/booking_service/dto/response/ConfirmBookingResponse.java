package com.micro.booking_service.dto.response;

import java.time.Instant;
import java.util.UUID;

public record ConfirmBookingResponse(
        UUID bookingId,
        UUID seatId,
        String seatNumber,
        String status,
        Instant confirmedAt
) {}
