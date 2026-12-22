package com.micro.booking_service.service;

import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class BookingExpiryTransactionService {

    @Autowired
    private SeatInventoryRepository seatRepository ;
    @Autowired
    private BookingRepository bookingRepository ;

    //This method of this service class is called in the wrapper service [ BookingExpiryService ] inside a loop for all the seat in a batch

    //Propagation = Requires new - Creates a new Transaction ( Default propagation [ REQUIRED ] also does that )
    //But it does not join an existing transaction( which the default propagation does  )
    //It has Independent commit and rollback
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireSeat(UUID seatId){

        //Acquire seat Lock for requested seat
        Optional<SeatInventory> optSeat = seatRepository.findExpiredSeatForUpdate(seatId) ;


        //Skip the seat if the seat is no longer available for expiry .
        if (optSeat.isEmpty()){ return false ; }

        SeatInventory seat = optSeat.get() ; // if the seat is available for expiry
        //Find the active Bookings related to the seat retievcd as we need to mark the
        //Booking as EXPIRED .

        boolean paymentPending =
                bookingRepository.existsBySeat_IdAndStatus(
                        seat.getId(),
                        BookingStatus.PAYMENT_PENDING
                );

        if (paymentPending) {
            return false;
        }

        Booking booking = bookingRepository.findBySeat_IdAndStatus(
                seatId ,
                BookingStatus.HELD
        ).orElseThrow(()->new IllegalStateException("HELD booking not found for the seat requested")) ;

        //Validate Booking consistency

        if (!booking.getUserId().equals(seat.getHeldByUserId())){
            throw new IllegalStateException("User mismatch for Holding the seat and Booking instance ") ;
        }

        //Valid booking to expire - go ahead and expire the booking
        booking.setStatus(BookingStatus.EXPIRED);

        //If the Booking is expired then release the seat dependencies as well
        seat.setHeldByUserId(null);
        seat.setHoldExpiresAt(null);
        seat.setStatus(SeatStatus.AVAILABLE);

        return true ; //On successfully expiring the booking , let the wrapper class know the status of this seat has been released .

    }

}
