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

    //Select for update = pessimistic lock , skip locked is for multiple instance handling and efficient usage of resources
    //skips the entries that are already locked by another instance .
    @Query(value = """
        SELECT *
        FROM seat_inventory
        WHERE id = :seatId
        AND status = 'HELD'
        AND hold_expires_at <= CURRENT_TIMESTAMP
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    Optional<SeatInventory> findExpiredSeatForUpdate(
            @Param("seatId") UUID seatId
    );

    //No locking concept here - Just receive the seat ids that are expired
    @Query(value = """
        SELECT id
        FROM seat_inventory
        WHERE status = 'HELD'
        AND hold_expires_at <= CURRENT_TIMESTAMP
        ORDER BY hold_expires_at ASC, id ASC
        LIMIT :batchSize
        """, nativeQuery = true)
    List<UUID> findExpiredSeatIds(
            @Param("batchSize") int batchSize
    );
}
