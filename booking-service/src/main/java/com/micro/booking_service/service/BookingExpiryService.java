package com.micro.booking_service.service;

import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import jakarta.transaction.Transactional;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.slf4j.Logger ;

import java.util.List;
import java.util.UUID;

@Service
public class BookingExpiryService {

    @Autowired
    private SeatInventoryRepository seatRepository ;
    @Autowired
    private BookingRepository bookingRepository ;
    @Autowired
    private BookingExpiryTransactionService expiryTransactionService ;

    private static final Logger log = LoggerFactory.getLogger(BookingExpiryService.class) ;

    public int expireBatch(int batchSize){

        //Find the Expired seat Ids for batch size [input parameter]
        List<UUID> expiredSeatsId = seatRepository.findExpiredSeatIds(batchSize);

        int expiredCount = 0 ;

        for(UUID seatId : expiredSeatsId ) {
            try {
                boolean expired = expiryTransactionService.expireSeat(seatId) ;
                if (expired){expiredCount += 1;}
            } catch (Exception e) {
                log.error("Failed to expire seat{}" , seatId);
            }
        }

        return expiredCount ;
    }

}
