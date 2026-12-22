package com.micro.booking_service.controller;

import com.micro.booking_service.client.WalletClient;
import com.micro.booking_service.dto.request.WalletTransactionRequest;
import com.micro.booking_service.dto.response.WalletResponse;
import com.micro.booking_service.dto.response.WalletTransactionResponse;
import com.micro.booking_service.service.WalletIntegrationService;
import com.micro.booking_service.service.WalletPaymentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/test")
public class IntegrationTestController {

    //This Wallet Integration service is equiped with Circuit breaker
    @Autowired
    private WalletIntegrationService walletIntegrationService;
    @Autowired
    private WalletPaymentService walletPaymentService ;

    @GetMapping("/{userId}")
    public WalletResponse getWallet(@PathVariable UUID userId) {
        //This function handles circuit breaking if the Wallet service is down
        //It also handles the Fiegn exception if the wallet is not found , else return the HTTPStatus 503 - service unavailable .
        return walletIntegrationService.getWallet(userId) ;
    }

    @PostMapping("/debit")
    public WalletTransactionResponse debitWallet(
            @RequestBody WalletTransactionRequest request
    ) {

        return walletPaymentService.debitWallet(
                request.referenceId(),
                request.userId(),
                request.amount()
        );
    }

    @PostMapping("/refund")
    public WalletTransactionResponse refundWallet(
            @RequestBody WalletTransactionRequest request
    ) {

        return walletPaymentService.refundWallet(
                request.referenceId(),
                request.userId(),
                request.amount()
        );
    }

}
