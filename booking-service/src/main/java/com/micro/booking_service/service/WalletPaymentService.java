package com.micro.booking_service.service;

import com.micro.booking_service.client.WalletClient;
import com.micro.booking_service.dto.request.WalletTransactionRequest;
import com.micro.booking_service.dto.response.WalletTransactionResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class WalletPaymentService {

    @Autowired
    private WalletClient walletClient ;

    public WalletTransactionResponse debitWallet(
            UUID bookingId ,
            UUID userId ,
            BigDecimal amount
    ){
        //Create the Wallet Transaction request dto with the booking id and user id

        WalletTransactionRequest request = new WalletTransactionRequest(
                userId ,
                amount ,
                bookingId ,
                "debit-"+bookingId
        ) ;
        return walletClient.debitWallet(request) ;
    }

    public WalletTransactionResponse refundWallet(
            UUID userId ,
            UUID bookingId ,
            BigDecimal amount
    ) {

        WalletTransactionRequest request = new WalletTransactionRequest(
                userId ,
                amount ,
                bookingId ,
                "refund-"+bookingId
        ) ;

        return walletClient.refundWallet(request) ;

    }

}

