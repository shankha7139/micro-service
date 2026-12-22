package com.micro.booking_service.dto.request;

import java.math.BigDecimal;
import java.util.UUID;

public record WalletTransactionRequest(
        UUID userId,
        BigDecimal amount,
        UUID referenceId,
        String idempotencyKey
) {
}