package com.example.wallet_service.controller;


import com.example.wallet_service.dto.request.CreateWalletRequest;
import com.example.wallet_service.dto.request.WalletTransactionRequest;
import com.example.wallet_service.dto.response.WalletResponse;
import com.example.wallet_service.dto.response.WalletTransactionHistoryResponse;
import com.example.wallet_service.dto.response.WalletTransactionResponse;
import com.example.wallet_service.service.WalletService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    @Autowired
    private WalletService walletService ;

    private static final Logger log =
            LoggerFactory.getLogger(WalletController.class);

    @Value("${server.port}")
    private int serverPort;

    //Wallet Creation and retrieval URLs ---------------------------
    @PostMapping
    public ResponseEntity<WalletResponse> createWallet(@Valid @RequestBody CreateWalletRequest request){
        WalletResponse response = walletService.createWallet(request) ;

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response) ;
    }

    @GetMapping("/{userId}")
    public ResponseEntity<WalletResponse> getWallet( @PathVariable UUID userId ){

        log.info("Wallet request served by instance: {}", serverPort);

        return ResponseEntity.ok(
                walletService.getWallet(userId)
        );

    }
    //Wallet URLs ----------------------^^^^^^------------------------------

    //Wallet Transaction URLS----------||||||||-----------------------------

    @PostMapping("/credit")
    public ResponseEntity<WalletTransactionResponse> creditWallet(
            @Valid @RequestBody WalletTransactionRequest request) {

        WalletTransactionResponse response =
                walletService.creditWallet(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/debit")
    public ResponseEntity<WalletTransactionResponse> debitWallet(
            @Valid @RequestBody WalletTransactionRequest request) {

        WalletTransactionResponse response =
                walletService.debitWallet(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }


    @PostMapping("/refund")
    public ResponseEntity<WalletTransactionResponse> refundWallet(
            @Valid @RequestBody WalletTransactionRequest request) {

        WalletTransactionResponse response =
                walletService.refundWallet(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    //Wallet Transaction URLs------------^^^^^^^^^^--------------------------------


    //Pagination URL --------------------||||||||||------------------------------
    @GetMapping("/{userId}/transactions")
    public ResponseEntity<WalletTransactionHistoryResponse>
    getTransactionHistory(

            @PathVariable UUID userId,

            @RequestParam(defaultValue = "0") int page,

            @RequestParam(defaultValue = "10") int size) {

        WalletTransactionHistoryResponse response =
                walletService.getTransactionHistory(
                        userId,
                        page,
                        size
                );

        return ResponseEntity.ok(response);
    }


}
