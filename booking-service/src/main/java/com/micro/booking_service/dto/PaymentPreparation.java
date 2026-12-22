package com.micro.booking_service.dto;

import com.micro.booking_service.dto.response.ConfirmBookingResponse;

public record PaymentPreparation(
        PaymentContext paymentContext,
        ConfirmBookingResponse existingResponse
) {

    public boolean requiresPayment() {
        return paymentContext != null;
    }
}
