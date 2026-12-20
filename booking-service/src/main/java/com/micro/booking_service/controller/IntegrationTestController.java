package com.micro.booking_service.controller;

import com.micro.booking_service.client.WalletClient;
import com.micro.booking_service.dto.response.WalletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/test")
public class IntegrationTestController {

    @Autowired
    private WalletClient walletClient ;

    @GetMapping("/{userId}")
    public WalletResponse getWallet(@PathVariable UUID userId) {
        return walletClient.getWallet(userId) ;
    }

}
