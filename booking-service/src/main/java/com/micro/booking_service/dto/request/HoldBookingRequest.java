package com.micro.booking_service.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record HoldBookingRequest(

        @NotNull
        UUID seatId,

        @NotNull
        UUID userId,

        @NotBlank
        String idempotencyKey

) {}
