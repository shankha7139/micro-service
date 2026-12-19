package com.example.wallet_service.controller;


import com.example.wallet_service.dto.request.CreateWalletRequest;
import com.example.wallet_service.dto.response.WalletResponse;
import com.example.wallet_service.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    private WalletService walletService ;

    @PostMapping
    public ResponseEntity<WalletResponse> createWallet(@Valid @RequestBody CreateWalletRequest request){
        WalletResponse response = walletService.createWallet(request) ;

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response) ;
    }

    @GetMapping("/{userId}")
    public ResponseEntity<WalletResponse> getWallet( @PathVariable UUID userId ){

        return ResponseEntity.ok(
                walletService.getWallet(userId)
        );

    }

}
