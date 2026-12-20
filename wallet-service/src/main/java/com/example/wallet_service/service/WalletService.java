package com.example.wallet_service.service;

import com.example.wallet_service.dto.request.CreateWalletRequest;
import com.example.wallet_service.dto.request.WalletTransactionRequest;
import com.example.wallet_service.dto.response.WalletResponse;
import com.example.wallet_service.dto.response.WalletTransactionHistoryResponse;
import com.example.wallet_service.dto.response.WalletTransactionResponse;
import com.example.wallet_service.entity.Wallet;
import com.example.wallet_service.entity.WalletTransaction;
import com.example.wallet_service.enums.TransactionType;
import com.example.wallet_service.repository.WalletRepository;
import com.example.wallet_service.repository.WalletTransactionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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

    @Transactional
    public WalletTransactionResponse refundWallet(WalletTransactionRequest request){

        //Before doing anything aquire the pessimistic lock on the wallet row
        //associated with the userId from the request
        //LOCK ON THE WALLET ROW
        Wallet wallet = walletRepository.findByUserIdForUpdate(request.userId())
                .orElseThrow(()->new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No wallet for the Requested User Id is available"
                )) ;

        Optional<WalletTransaction> existingTransation = walletTransactionRepository.findByWallet_IdAndIdempotencyKey(
                wallet.getId() ,
                request.idempotencyKey()
        ) ;
        //If already the existing Transaction is present then handle the request
        if(existingTransation.isPresent()){
            return handleExistingTransaction(
                    existingTransation.get() ,
                    request ,
                    TransactionType.REFUND
            ) ;
        }

        //Retrieve the Original Debit transaction
        //As the reference id will be the same as the original debit transaction
        //just the transaction type will be "debit" in the wallet transaction database .
        //why will the reference id be same ??????
        //the reference id is something like the Booking id ...
        //for a booking id B001 you made a debit transaction of 500 rs
        //Now for the refund transaction the Booking id B001 must be the same for the
        //refund of 500 rs
        WalletTransaction originalDebit = walletTransactionRepository.findByWallet_IdAndReferenceIdAndTransactionType(
                wallet.getId() ,
                request.referenceId() ,
                TransactionType.DEBIT
        ).orElseThrow(()-> new ResponseStatusException(
                HttpStatus.CONFLICT ,
                "Original Debit Transaction Not Found"
        )) ;

        //After getiing the Original debit Transaction we need to varify if the Debit
        //Amount is the same as the refund requested amount ?
        //Warna jyada paisa thodi de dega bhai
        if( originalDebit.getAmount().compareTo(request.amount()) != 0 ){
            throw   new ResponseStatusException(
                    HttpStatus.CONFLICT ,
                    "The Original debit amount and the refund amount does not match"
            ) ;
        }

        //Before issuing the Refund , check whether the refund has already been processed or not,
        //If not then , Issue the refund
        if( walletTransactionRepository.existsByWallet_IdAndReferenceIdAndTransactionType(
                wallet.getId() ,
                request.referenceId() ,
                TransactionType.REFUND
        ) ){
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT ,
                    "The Refund already has been Issued"
            ) ;
        }

        //COMPUTE THE ACTUAL REFUND MAMLA
        BigDecimal balanceBefore = wallet.getBalance();
        BigDecimal balanceAfter = balanceBefore.add(originalDebit.getAmount());

        wallet.setBalance(balanceAfter); //DIRTY CHECKING AS USUAL

        //Create refund ledger entry
        //New Refund = new refund wallet Transaction entry
        WalletTransaction transaction = new WalletTransaction();

        transaction.setWallet(wallet);
        transaction.setTransactionType(TransactionType.REFUND);
        transaction.setAmount(originalDebit.getAmount());
        transaction.setBalanceBefore(balanceBefore);
        transaction.setBalanceAfter(balanceAfter);
        transaction.setReferenceId(request.referenceId());
        transaction.setIdempotencyKey(request.idempotencyKey());

        transaction = walletTransactionRepository.save(transaction);

        return mapToTransactionResponse(transaction) ;
    }


    @Transactional(readOnly = true)
    public WalletTransactionHistoryResponse getTransactionHistory(
            UUID userId,
            int page,
            int size) {

        // 1. Validate pagination parameters
        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        // 2. Retrieve the wallet
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Wallet not found"
                ));

        // 3. Construct pagination requirements
        Pageable pageable = PageRequest.of(page, size);

        // 4. Retrieve transaction records
        Page<WalletTransaction> transactionPage =
                walletTransactionRepository
                        .findByWallet_IdOrderByCreatedAtDescIdDesc(
                                wallet.getId(),
                                pageable
                        );

        // 5. Convert entities into response DTOs
        Page<WalletTransactionResponse> responsePage =
                transactionPage.map(this::mapToTransactionResponse);

        // 6. Construct final paginated response
        return new WalletTransactionHistoryResponse(
                responsePage.getContent(),
                responsePage.getNumber(),
                responsePage.getSize(),
                responsePage.getTotalElements(),
                responsePage.getTotalPages(),
                responsePage.isFirst(),
                responsePage.isLast()
        );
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
