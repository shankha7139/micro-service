package com.micro.booking_service.scheduler;


import com.micro.booking_service.service.BookingExpiryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class BookingExpiryScheduler {

    public static final Logger log = LoggerFactory.getLogger(BookingExpiryScheduler.class) ;

    @Autowired
    private BookingExpiryService bookingExpiryService ;

    @Scheduled(fixedDelay = 5000)
    public void expireBookings(){

        try {
            int expiredCount = bookingExpiryService.expireBatch(100) ;
            if (expiredCount > 0){
                log.info(" Successfully expired {} bookings " , expiredCount);
            }
        } catch (Exception e) {
            log.error("Booking expiry scheduler failed " , e);
        }

    }

}
