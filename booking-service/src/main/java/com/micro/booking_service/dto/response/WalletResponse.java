package com.micro.booking_service.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record WalletResponse(

        UUID walletId,
        UUID userId,
        BigDecimal balance,
        String currency,
        Instant createdAt,
        Instant updatedAt

) {
}