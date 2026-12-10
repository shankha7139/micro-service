package com.micro.booking_service.repository;

import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SeatInventoryRepository
        extends JpaRepository<SeatInventory, UUID> {

    List<SeatInventory> findByEventId(UUID eventId);

    List<SeatInventory> findByEventIdAndStatus(
            UUID eventId,
            SeatStatus status
    );
}
