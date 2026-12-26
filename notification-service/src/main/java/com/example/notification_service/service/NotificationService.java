package com.example.notification_service.service;

import com.example.notification_service.kafka.event.BookingConfirmedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    public static final Logger log = LoggerFactory.getLogger(NotificationService.class) ;

    public void sendBookingConfirmation(BookingConfirmedEvent event){
        System.out.println("Booking confirmation notification : " + event);
    }

}
