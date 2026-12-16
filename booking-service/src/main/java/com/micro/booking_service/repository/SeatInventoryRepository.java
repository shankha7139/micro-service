package com.micro.booking_service.repository;

import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SeatInventoryRepository
        extends JpaRepository<SeatInventory, UUID> {

    List<SeatInventory> findByEventId(UUID eventId);

    List<SeatInventory> findByEventIdAndStatus(
            UUID eventId,
            SeatStatus status
    );

    //Select for Update logic in pessimestic lock .
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SeatInventory s WHERE s.id = :seatId")
    Optional<SeatInventory> findByIdForUpdate(
            @Param("seatId") UUID seatId
    );
}
