package com.micro.booking_service.service;

import com.micro.booking_service.dto.request.ConfirmBookingRequest;
import com.micro.booking_service.dto.request.HoldBookingRequest;
import com.micro.booking_service.dto.response.ConfirmBookingResponse;
import com.micro.booking_service.dto.response.HoldBookingResponse;
import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.lock.SeatLockManager;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class BoookingService {

    @Autowired
    private SeatInventoryRepository seatInventoryRepository ;
    @Autowired
    private BookingRepository bookingRepository ;

    private final SeatLockManager seatLockManager;
    private final BookingTransactionService bookingTransactionService ;

    public BoookingService(SeatLockManager seatLockManager, BookingTransactionService bookingTransactionService) {
        this.seatLockManager = seatLockManager;
        this.bookingTransactionService = bookingTransactionService;
    }

    //@Transactional // the booking and updation of the seat inventory should be a concurrent task
    //The Transactional anotation was removed because -
    //If we use the reenternet lock in this block with try and catch the finally block runs before the
    //Spring commits the transaction

//    To avoid it, we'll use a separate transactional method.
//    The outer method acquires the lock, calls the transactional method through a Spring bean proxy,
//    waits for its transaction to commit, and only then releases the lock.

    //Bhai @Transaction se already DB pe ek row me lock lagta hai
    //Ab tu @transaction method ke andar hi koi lock release kar dega toh dikkat hai na
    //isi liye wrapper method me lock lagao aur inner method ya service ko @Transactional declare kro
    // warna databse state aur FLUSH state match nai karega aur exception throw krega
    //Kyuki @transaction ka lock khulne aur commit hone se pehle tum lock release kar diye hoo ,
    //kya pata koi ake tumhari booking ko ched de so reccurring state and supposed db state will ot match
    //resulting in eception //
    public HoldBookingResponse holdSeat(@Valid HoldBookingRequest request) {

        //Reenterent Lock can prevent Race condition from happening in a single Instance of a Service or a Single JVM
        //Consider there are multiple instances of a single microservice
        //Both the renterenet locks are accuiered as both are runniig on different JVMs and there is No Shared Heap memory to prevent the unique locking of a resource
        ReentrantLock lock = seatLockManager.getLock(request.seatId());

        System.out.println(request.userId() + " : Waiting for lock");

        lock.lock();

        try {
            System.out.println(request.userId() + " : Lock acquired");
            return bookingTransactionService.holdSeatInTransaction(request);
        } finally {
            lock.unlock();
        }

        //Bhai Flush , Proxy design pattern , @Transactionl ke sath Flush aur commit ka kya lena dena
        //flush ka lifecycle - transient , closed , comitted state wagera dekho accha se
        // lock ke sath flush aur transactional kaise chalega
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
