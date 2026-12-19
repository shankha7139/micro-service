package com.micro.booking_service.repository;


import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    //Retrieve the Seat for booking confirmation [ seat related to the requested booking id ]
    //Here we are not using any pessimestic lock because we will use the pessimestic seat lock deom the
    //seat inventory repository in the consumer method of booking service .
    @Query("""
        SELECT b.seat.id
        FROM Booking b
        WHERE b.id = :bookingId
        """)
    Optional<UUID> findSeatIdByBookingId(
            @Param("bookingId") UUID bookingId
    );
}