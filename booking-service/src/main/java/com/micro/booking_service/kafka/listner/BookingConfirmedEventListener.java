package com.micro.booking_service.kafka.listner;

import com.micro.booking_service.kafka.event.BookingConfirmedEvent;
import com.micro.booking_service.kafka.producer.BookingEventProducer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class BookingConfirmedEventListener {

    @Autowired
    private BookingEventProducer bookingEventProducer ;

    private static final Logger log =
            LoggerFactory.getLogger(
                    BookingConfirmedEventListener.class
            );

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void handleBookingConfirmed(BookingConfirmedEvent event){

        log.info(
                "Booking committed. Publishing event for booking: {}",
                event.bookingId()
        );

        try {
            bookingEventProducer.publishBookingConfirmedEvent(event);
        } catch (RuntimeException exception) {
            log.error(
                    "Could not initiate Kafka publishing for event: {}",
                    event.eventId(),
                    exception
            );
        }

    }

}
