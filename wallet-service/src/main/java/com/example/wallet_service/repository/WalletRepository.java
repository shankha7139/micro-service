package com.example.wallet_service.repository;

import com.example.wallet_service.entity.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet , UUID> {

    Optional<Wallet> findByUserId(UUID userId) ;

    boolean existsByUserId(UUID userId) ;

}
