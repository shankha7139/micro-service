package com.micro.booking_service.service;

import com.micro.booking_service.client.WalletClient;
import com.micro.booking_service.dto.response.WalletResponse;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class WalletIntegrationService {

    private static final Logger log =
            LoggerFactory.getLogger(WalletIntegrationService.class);

    @Autowired
    private WalletClient walletClient;

    @CircuitBreaker(
            name = "walletService",
            fallbackMethod = "walletFallback"
    )
    public WalletResponse getWallet(UUID userId) {

        log.info("Attempting Wallet Service call");

        return walletClient.getWallet(userId);
    }

    public WalletResponse walletFallback(
            UUID userId,
            Throwable exception
    ) {

        log.warn("Wallet fallback triggered: {}",
                exception.getClass().getSimpleName());

        if (exception instanceof FeignException.NotFound) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Wallet not found"
            );
        }

        throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Wallet Service is temporarily unavailable"
        );
    }

}
