package com.example.wallet_service.dto.response;

public record WalletErrorResponse(
        String code,
        String message
) {
}
