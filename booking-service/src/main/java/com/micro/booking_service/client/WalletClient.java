package com.micro.booking_service.client;

import com.micro.booking_service.dto.request.WalletTransactionRequest;
import com.micro.booking_service.dto.response.WalletResponse;
import com.micro.booking_service.dto.response.WalletTransactionResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.UUID;

@FeignClient(name = "wallet-service")
public interface WalletClient {

    @GetMapping("api/wallets/{userId}")
    WalletResponse getWallet(@PathVariable UUID userId ) ;

    @PostMapping("api/wallets/debit")
    WalletTransactionResponse debitWallet(@RequestBody WalletTransactionRequest request ) ;

    @PostMapping("api/wallets/refund")
    WalletTransactionResponse refundWallet(@RequestBody WalletTransactionRequest request ) ;

}
