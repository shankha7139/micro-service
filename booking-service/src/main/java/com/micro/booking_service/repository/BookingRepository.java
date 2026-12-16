package com.micro.booking_service.repository;


import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BookingRepository
        extends JpaRepository<Booking, UUID> {

    Optional<Booking> findByUserIdAndIdempotencyKey(
            UUID userId,
            String idempotencyKey
    );

    boolean existsBySeat_IdAndStatus(
            UUID seatId,
            BookingStatus status
    );

    Optional<Booking> findBySeat_IdAndStatus(
            UUID seatId,
            BookingStatus status
    );
}