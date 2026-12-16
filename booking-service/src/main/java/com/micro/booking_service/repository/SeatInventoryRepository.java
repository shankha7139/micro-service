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
    @Query("SELECT s FROM SeatInventory s WHERE s.id = :seatId") //JPQL - jakarta persistence query language
    Optional<SeatInventory> findByIdForUpdate(
            @Param("seatId") UUID seatId
    );

    @Query(value = """
        SELECT *
        FROM seat_inventory
        WHERE status = 'HELD'
        AND hold_expires_at <= CURRENT_TIMESTAMP
        ORDER BY hold_expires_at ASC, id ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<SeatInventory> findExpiredSeatsForUpdate(
            @Param("batchSize") int batchSize
    );
}
