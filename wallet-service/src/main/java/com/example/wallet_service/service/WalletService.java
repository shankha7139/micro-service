package com.example.wallet_service.service;

import com.example.wallet_service.dto.request.CreateWalletRequest;
import com.example.wallet_service.dto.request.WalletTransactionRequest;
import com.example.wallet_service.dto.response.WalletResponse;
import com.example.wallet_service.dto.response.WalletTransactionResponse;
import com.example.wallet_service.entity.Wallet;
import com.example.wallet_service.entity.WalletTransaction;
import com.example.wallet_service.enums.TransactionType;
import com.example.wallet_service.repository.WalletRepository;
import com.example.wallet_service.repository.WalletTransactionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Service
public class WalletService {

    @Autowired
    private WalletRepository walletRepository ;
    @Autowired
    private WalletTransactionRepository walletTransactionRepository ;

    @Transactional
    public WalletResponse createWallet(CreateWalletRequest request) {

        if (walletRepository.existsByUserId(request.userId())){
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT ,
                    "Wallet already exists for requested userID : " + request.userId()
            ) ;
        }

        Wallet wallet = new Wallet() ;
        wallet.setUserId(request.userId());
        wallet.setBalance(new BigDecimal("0.00"));
        wallet.setCurrency("INR");

        wallet = walletRepository.save(wallet);

        return mapToWalletResponse(wallet);

    }

    @Transactional(readOnly = true)
    public WalletResponse getWallet(UUID userId) {

        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Wallet not found"
                ));

        return mapToWalletResponse(wallet);
    }

    @Transactional
    public WalletTransactionResponse creditWallet(WalletTransactionRequest request ){

        //Check the wallet even exists for the user in the request or not
        //If exists then retrieve the wallet or else throw exception

        Wallet wallet = walletRepository.findByUserIdForUpdate(request.userId())
                .orElseThrow(()->new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No Wallet exists for the Requested User"
                )) ;

        //Check Idempotency for the same incoming request
        Optional<WalletTransaction> existingTransaction =
                walletTransactionRepository
                        .findByWallet_IdAndIdempotencyKey(
                                wallet.getId(),
                                request.idempotencyKey()
                        );

        if (existingTransaction.isPresent()) {

            return handleExistingTransaction(
                    existingTransaction.get(),
                    request,
                    TransactionType.CREDIT
            );
        }

        //If wallet exists then proceed with the wallet credit creation .
        BigDecimal balanceBefore = wallet.getBalance();

        BigDecimal balanceAfter = balanceBefore.add(request.amount());

        wallet.setBalance(balanceAfter);

        WalletTransaction transaction = new WalletTransaction();

        transaction.setWallet(wallet);
        transaction.setTransactionType(TransactionType.CREDIT);
        transaction.setAmount(request.amount());
        transaction.setBalanceBefore(balanceBefore);
        transaction.setBalanceAfter(balanceAfter);
        transaction.setReferenceId(request.referenceId());
        transaction.setIdempotencyKey(request.idempotencyKey());

        transaction = walletTransactionRepository.save(transaction);

        return mapToTransactionResponse(transaction);

    }

    @Transactional
    public WalletTransactionResponse debitWallet(WalletTransactionRequest request) {

        Wallet wallet = walletRepository.findByUserIdForUpdate(request.userId())
                .orElseThrow(()->new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No wallet for the requested User Id is available"
                )) ;


        //Check Idempotency check for the Same
        Optional<WalletTransaction> existingTransaction =
                walletTransactionRepository
                        .findByWallet_IdAndIdempotencyKey(
                                wallet.getId(),
                                request.idempotencyKey()
                        );

        if (existingTransaction.isPresent()) {

            return handleExistingTransaction(
                    existingTransaction.get(),
                    request,
                    TransactionType.DEBIT
            );
        }


        // Business-level duplicate payment check
        if (walletTransactionRepository
                .existsByWallet_IdAndReferenceIdAndTransactionType(
                        wallet.getId(),
                        request.referenceId(),
                        TransactionType.DEBIT
                )) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment already processed for this reference"
            );
        }


        BigDecimal balanceBefore = wallet.getBalance();

        if (balanceBefore.compareTo(request.amount()) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient wallet balance"
            );
        }

        BigDecimal balanceAfter =
                balanceBefore.subtract(request.amount());

        wallet.setBalance(balanceAfter);

        WalletTransaction transaction = new WalletTransaction();

        transaction.setWallet(wallet);
        transaction.setTransactionType(TransactionType.DEBIT);
        transaction.setAmount(request.amount());
        transaction.setBalanceBefore(balanceBefore);
        transaction.setBalanceAfter(balanceAfter);
        transaction.setReferenceId(request.referenceId());
        transaction.setIdempotencyKey(request.idempotencyKey());

        transaction = walletTransactionRepository.save(transaction);

        return mapToTransactionResponse(transaction);

    }


    private WalletTransactionResponse handleExistingTransaction(
            WalletTransaction existingTransaction,
            WalletTransactionRequest request,
            TransactionType expectedType) {

        boolean sameAmount =
                existingTransaction.getAmount()
                        .compareTo(request.amount()) == 0;

        boolean sameReference =
                existingTransaction.getReferenceId()
                        .equals(request.referenceId());

        boolean sameTransactionType =
                existingTransaction.getTransactionType()
                        == expectedType;

        if (!sameAmount || !sameReference || !sameTransactionType) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key already used for a different transaction"
            );
        }

        return mapToTransactionResponse(existingTransaction);
    }


    private WalletResponse mapToWalletResponse(Wallet wallet) {

        return new WalletResponse(
                wallet.getId(),
                wallet.getUserId(),
                wallet.getBalance(),
                wallet.getCurrency(),
                wallet.getCreatedAt(),
                wallet.getUpdatedAt()
        );
    }


    private WalletTransactionResponse mapToTransactionResponse(
            WalletTransaction transaction) {

        return new WalletTransactionResponse(
                transaction.getId(),
                transaction.getWallet().getId(),
                transaction.getWallet().getUserId(),
                transaction.getTransactionType(),
                transaction.getAmount(),
                transaction.getBalanceBefore(),
                transaction.getBalanceAfter(),
                transaction.getReferenceId(),
                transaction.getCreatedAt()
        );
    }


}
