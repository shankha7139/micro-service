package com.example.wallet_service.exception;


import com.example.wallet_service.dto.response.WalletErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class WalletExceptionHandler {

    @ExceptionHandler(InsufficientBalanceException.class)
    public ResponseEntity<WalletErrorResponse>
    handleInsufficientBalance(
            InsufficientBalanceException exception
    ) {

        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(new WalletErrorResponse(
                        "INSUFFICIENT_BALANCE",
                        exception.getMessage()
                ));
    }
}
