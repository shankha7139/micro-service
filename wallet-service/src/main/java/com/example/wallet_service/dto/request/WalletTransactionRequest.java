package com.example.wallet_service.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record WalletTransactionRequest(

        @NotNull
        UUID userId,

        @NotNull
        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @NotNull
        UUID referenceId,

        @NotBlank
        @Size(max = 100)
        String idempotencyKey

) {}
