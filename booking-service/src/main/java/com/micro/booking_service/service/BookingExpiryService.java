package com.micro.booking_service.service;

import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class BookingExpiryService {

    @Autowired
    private SeatInventoryRepository seatRepository ;
    @Autowired
    private BookingRepository bookingRepository ;

    @Transactional
    public int expireBatch(int batchSize){

        //Find and lock(select) for update[Skip locked] the expired seats
        List<SeatInventory> expiredSeats = seatRepository.findExpiredSeatsForUpdate(batchSize);

        //process each of the expired seats
        for (SeatInventory seat : expiredSeats){

            //find the corresponding booking entry for the seat
            Booking booking = bookingRepository.findBySeat_IdAndStatus(seat.getId() , BookingStatus.HELD)
                    .orElseThrow(() -> new IllegalStateException("HELD booking not found for seat id : " + seat.getId()) ) ;

            //Validate Data consistancy
            if (!booking.getUserId().equals(seat.getHeldByUserId())){
                throw new IllegalStateException("Booking holder mismatch for the seat : " + seat.getId()) ;
            }

            //Expire the Booking
            booking.setStatus(BookingStatus.EXPIRED);

            //Release the Hold on seat inventory table for the seat
            seat.setStatus(SeatStatus.AVAILABLE);
            seat.setHeldByUserId(null);
            seat.setHoldExpiresAt(null);

            //TIP : Notice in these entity update cases we do not explicitly write save()
            //because hibernate detects the changes and saves them to database
            //this is called DIRTY CHECKING

        }

        return expiredSeats.size() ;

    }

}
