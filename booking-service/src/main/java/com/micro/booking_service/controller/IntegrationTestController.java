package com.micro.booking_service.controller;

import com.micro.booking_service.client.WalletClient;
import com.micro.booking_service.dto.response.WalletResponse;
import com.micro.booking_service.service.WalletIntegrationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/test")
public class IntegrationTestController {

    //This Wallet Integration service is equiped with Circuit breaker
    @Autowired
    private WalletIntegrationService walletIntegrationService;

    @GetMapping("/{userId}")
    public WalletResponse getWallet(@PathVariable UUID userId) {
        //This function handles circuit breaking if the Wallet service is down
        //It also handles the Fiegn exception if the wallet is not found , else return the HTTPStatus 503 - service unavailable .
        return walletIntegrationService.getWallet(userId) ;
    }

}
