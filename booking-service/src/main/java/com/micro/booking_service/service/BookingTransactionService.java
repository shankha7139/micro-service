package com.micro.booking_service.service;

import com.micro.booking_service.dto.request.HoldBookingRequest;
import com.micro.booking_service.dto.response.HoldBookingResponse;
import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;

@Service
public class BookingTransactionService {

    @Autowired
    private SeatInventoryRepository seatRepository ;
    @Autowired
    private BookingRepository bookingRepository ;

    @Transactional
    public HoldBookingResponse holdSeatInTransaction(
            HoldBookingRequest request) {

        var existingBooking = bookingRepository.findByUserIdAndIdempotencyKey(
                        request.userId(),
                        request.idempotencyKey()
                );

        //If the booking already exists then return the existing booking
        if (existingBooking.isPresent()) {
            Booking existing = existingBooking.get();
            SeatInventory existingSeat = existing.getSeat();

            return new HoldBookingResponse(
                    existing.getId(),
                    existingSeat.getId(),
                    existingSeat.getSeatNumber(),
                    existing.getStatus().name(),
                    existingSeat.getHoldExpiresAt()
            );
        }

        //Fetch the requested seat and check if the seat is available or not ( Warna booking kiski krega bhai )
        //FindByIdForUpdate is for pessimestic lock logic . [ Select for Update thingy ]
        SeatInventory seat = seatRepository.findByIdForUpdate(request.seatId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Seat not found"));

        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Seat is not available");
        }

        //Seat available and good for booking .
        //Hold the seat for two minutes
        Instant expiryTime = Instant.now().plus(Duration.ofMinutes(2));

        seat.setStatus(SeatStatus.HELD);
        seat.setHeldByUserId(request.userId());
        seat.setHoldExpiresAt(expiryTime);

        //Create a Booking Record
        Booking booking = new Booking();
        booking.setSeat(seat);
        booking.setUserId(request.userId());
        booking.setStatus(BookingStatus.HELD);
        booking.setIdempotencyKey(request.idempotencyKey());

        booking = bookingRepository.save(booking);

        return new HoldBookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getStatus().name(),
                seat.getHoldExpiresAt()
        );
    }

}
