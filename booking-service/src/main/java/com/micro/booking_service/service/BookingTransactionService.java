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
            return handleExistingBooking(
                    existingBooking.get(), request
            );
        }

        //Fetch the requested seat and check if the seat is available or not ( Warna booking kiski krega bhai )
        //FindByIdForUpdate is for pessimestic lock logic . [ Select for Update thingy ]
        SeatInventory seat = seatRepository.findByIdForUpdate(request.seatId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Seat not found"));

        //if we do not keep this idempotency chck then
        //Consider the booking service is running on two instances
        //same request comes on both instances
        //first request accuieres the lock first and then craetes a booking based on the request
        //But the second request is same as the first one , so when the first one releases its lock and the second one
        //attempts to lock it gets the lock on the seat
        //if we dont keep this check is falls under the catagory of seat status != available
        //therfore returns conflict 409
        //but as the requests are same it should return the existing already booked attempt with first request
        // the firrst idempotency both pass because both are running on differnet instances and no one has yet reached the
        //critical section
        //after the execution of the critical section we see one request with 201 and other also woth 201 [ Because of the second idempotency check ]
        //Solved for multiple Instance SAME REQUEST - SAME IDEMPOTENT KEY - SAME SEAT - SAME USER

        existingBooking = bookingRepository.findByUserIdAndIdempotencyKey(
                        request.userId(),
                        request.idempotencyKey()
                );

        if (existingBooking.isPresent()) {
            return handleExistingBooking(
                    existingBooking.get(), request
            );
        }

        //Check after the critical section part that whether the booking exists or not fails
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
        booking.setAmount(seat.getPrice());

        booking = bookingRepository.save(booking);

        return new HoldBookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getStatus().name(),
                seat.getHoldExpiresAt() ,
                booking.getAmount()
        );
    }


    //We have already matched the user id and idempotency key , now we need to match that if the seat
    //associated with the already existing booking is same as the seat comming with the request or not
    //[ reusable method ]
    private HoldBookingResponse handleExistingBooking(
            Booking booking,
            HoldBookingRequest request) {

        if (!booking.getSeat().getId().equals(request.seatId())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key already used for a different seat"
            );
        }

        SeatInventory seat = booking.getSeat();

        return new HoldBookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getStatus().name(),
                booking.getStatus() == BookingStatus.HELD
                        && booking.getUserId().equals(seat.getHeldByUserId())
                        ? seat.getHoldExpiresAt()
                        : null ,
                booking.getAmount()
        );
    }

}
