package com.example.wallet_service.repository;

import com.example.wallet_service.entity.WalletTransaction;
import com.example.wallet_service.enums.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

public interface WalletTransactionRepository
        extends JpaRepository<WalletTransaction, UUID> {

    Optional<WalletTransaction> findByWallet_IdAndIdempotencyKey(
            UUID walletId,
            String idempotencyKey
    );

    Page<WalletTransaction> findByWallet_IdOrderByCreatedAtDesc(
            UUID walletId,
            Pageable pageable
    );

    boolean existsByWallet_IdAndReferenceIdAndTransactionType(
            UUID walletId,
            UUID referenceId,
            TransactionType transactionType
    );

    Optional<WalletTransaction> findByWallet_IdAndReferenceIdAndTransactionType(
            UUID walletId,
            UUID referenceId,
            TransactionType transactionType
    );

    Page<WalletTransaction>
    findByWallet_IdOrderByCreatedAtDescIdDesc(
            UUID walletId,
            Pageable pageable
    );
}