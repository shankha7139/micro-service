package com.micro.booking_service.dto.response;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record WalletTransactionResponse(
        UUID transactionId,
        UUID walletId,
        UUID userId,
        String transactionType,
        BigDecimal amount,
        BigDecimal balanceBefore,
        BigDecimal balanceAfter,
        UUID referenceId,
        Instant createdAt
) {
}
