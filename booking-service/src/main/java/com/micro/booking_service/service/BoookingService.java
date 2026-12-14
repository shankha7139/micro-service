package com.micro.booking_service.service;

import com.micro.booking_service.dto.request.ConfirmBookingRequest;
import com.micro.booking_service.dto.request.HoldBookingRequest;
import com.micro.booking_service.dto.response.ConfirmBookingResponse;
import com.micro.booking_service.dto.response.HoldBookingResponse;
import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class BoookingService {

    @Autowired
    private SeatInventoryRepository seatInventoryRepository ;
    @Autowired
    private BookingRepository bookingRepository ;

    @Transactional // the booking and updation of the seat inventory should be a concurrent task
    public HoldBookingResponse holdSeat(@Valid HoldBookingRequest request) {

        var existingBooking = bookingRepository.findByUserIdAndIdempotencyKey(
                request.userId() ,
                request.idempotencyKey()
        ) ;
        //If the booking already exists then return the existing booking
        if (existingBooking.isPresent()){
            return toResponse( existingBooking.get() ) ;
        }

        //Fetch the requested seat and check if the seat is available or not ( Warna booking kiski krega bhai )
        SeatInventory seat = seatInventoryRepository.findById( request.seatId() )
                .orElseThrow( () -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No Seat with requested id exists in the repository ."
                )) ;

        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            throw  new ResponseStatusException(
                    HttpStatus.CONFLICT ,
                    "Seat Not available for Booking."
            ) ;
        }

        //Seat available and good for booking .
        //Hold the seat for two minutes
        Instant expiryTime = Instant.now().plus(Duration.ofMinutes(2));

        seat.setStatus(SeatStatus.HELD);
        seat.setHeldByUserId(request.userId());
        seat.setHoldExpiresAt(expiryTime);

        seatInventoryRepository.save(seat);

        // 5. Create a booking record
        Booking booking = new Booking();

        booking.setSeat(seat);
        booking.setUserId(request.userId());
        booking.setStatus(BookingStatus.HELD);
        booking.setIdempotencyKey(request.idempotencyKey());

        booking = bookingRepository.save(booking);

        // 6. Return the response
        return new HoldBookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getStatus().name(),
                seat.getHoldExpiresAt()
        );
    }

    public HoldBookingResponse toResponse(Booking booking){
        SeatInventory seat = booking.getSeat() ;

        return new HoldBookingResponse(
                booking.getId() ,
                seat.getId() ,
                seat.getSeatNumber() ,
                booking.getStatus().name() ,
                seat.getHoldExpiresAt()
        ) ;
    }

    @Transactional
    public ConfirmBookingResponse confirmBooking(UUID bookingId, ConfirmBookingRequest request) {

        //Check if there is any booking existing with that id or not at all ? if not return no booking with that request exists
        Booking booking = bookingRepository.findById(bookingId).
                orElseThrow(()-> new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No Booking with Requested Id found"
                )) ;

        //If booking exists then check that the booking belongs to the Requested User Id ,
        //as a user should be able to confirm only his/her booking .
        if( ! booking.getUserId().equals(request.userId()) ){
            throw  new ResponseStatusException(
                    HttpStatus.FORBIDDEN ,
                    "The Booking does not belong to the requested User"
            ) ;
        }

        //Booking must be in HELD state as expired of failed booking cant be proceeded with
        if (booking.getStatus() != BookingStatus.HELD) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Booking is not in HELD state"
            );
        }

        //check whether the hold for the seat has expired
        SeatInventory seat = booking.getSeat();
        if (!seat.getHoldExpiresAt().isAfter(Instant.now())) {

            booking.setStatus(BookingStatus.EXPIRED);

            // Release only if this booking's user is still the holder.
            if (seat.getStatus() == SeatStatus.HELD
                    && request.userId().equals(seat.getHeldByUserId())) {

                seat.setStatus(SeatStatus.AVAILABLE);
                seat.setHeldByUserId(null);
                seat.setHoldExpiresAt(null);
            }

            return new ConfirmBookingResponse(
                    booking.getId(),
                    seat.getId(),
                    seat.getSeatNumber(),
                    booking.getStatus().name(),
                    null
            );
        }

        //Now we are Ready to Confirm booking and lock the seat to the user if the payment proceeds within the expiry time
        seat.setStatus(SeatStatus.SOLD);
        seat.setHeldByUserId(null);
        seat.setHoldExpiresAt(null);

        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(Instant.now());

        return new ConfirmBookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getStatus().name(),
                booking.getConfirmedAt()
        );

    }
}
