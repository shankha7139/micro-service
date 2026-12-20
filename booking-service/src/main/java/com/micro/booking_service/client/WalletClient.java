package com.micro.booking_service.client;

import com.micro.booking_service.dto.response.WalletResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@FeignClient(name = "wallet-service")
public interface WalletClient {

    @GetMapping("api/wallets/{userId}")
    WalletResponse getWallet(@PathVariable UUID userId ) ;

}
