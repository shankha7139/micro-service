package com.micro.booking_service.dto.response;

public record WalletErrorResponse(
        String code,
        String message
) {
}
