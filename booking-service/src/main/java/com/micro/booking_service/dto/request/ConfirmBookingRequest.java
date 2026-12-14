package com.micro.booking_service.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ConfirmBookingRequest(
        @NotNull UUID userId
) {}
