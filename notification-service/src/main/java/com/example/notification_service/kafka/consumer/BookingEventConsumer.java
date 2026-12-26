package com.example.notification_service.kafka.consumer;

import com.example.notification_service.kafka.event.BookingConfirmedEvent;
import com.example.notification_service.service.NotificationService;
import com.netflix.discovery.converters.Auto;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class BookingEventConsumer {

    @Autowired
    private NotificationService notificationService ;

    private static final Logger log = LoggerFactory.getLogger(BookingEventConsumer.class) ;

    @KafkaListener(
            topics = "${seatrush.kafka.topics.booking-confirmed}"
    )
    public void consumeBookingConfirmed(ConsumerRecord<String , BookingConfirmedEvent> record ){

        BookingConfirmedEvent event = record.value() ;

        System.out.println("The event consumed" + event);
        log.info(
                "Event received | EventId: {} | Key: {} | " +
                        "Topic: {} | Partition: {} | Offset: {}",
                event.eventId(),
                record.key(),
                record.topic(),
                record.partition(),
                record.offset()
        );

        notificationService.sendBookingConfirmation(event);


    }

}
