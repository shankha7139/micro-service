package com.micro.booking_service.scheduler;


import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class BookingExpiryScheduler {

    @Scheduled(fixedDelay = 5000)
    public void expireBookings(){
        System.out.println("Expiry Scheduler running at : " + Instant.now());
    }

}
