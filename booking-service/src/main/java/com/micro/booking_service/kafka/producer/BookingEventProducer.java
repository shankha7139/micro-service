package com.micro.booking_service.kafka.producer;

import com.micro.booking_service.kafka.event.BookingConfirmedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

@Service
public class BookingEventProducer {

    private static final Logger log =
            LoggerFactory.getLogger(BookingEventProducer.class);

    private final KafkaTemplate<String, BookingConfirmedEvent>
            kafkaTemplate;

    private final String bookingConfirmedTopic;

    public BookingEventProducer(
            KafkaTemplate<String, BookingConfirmedEvent> kafkaTemplate,
            @Value("${seatrush.kafka.topics.booking-confirmed}")
            String bookingConfirmedTopic) {

        this.kafkaTemplate = kafkaTemplate;
        this.bookingConfirmedTopic = bookingConfirmedTopic;
    }

    public CompletableFuture<SendResult<String, BookingConfirmedEvent>>
    publishBookingConfirmedEvent(BookingConfirmedEvent event) {

        String key = event.bookingId().toString();

        return kafkaTemplate.send(
                bookingConfirmedTopic,
                key,
                event
        ).whenComplete((result, exception) -> {

            if (exception != null) {

                log.error(
                        "Failed to publish event: {} for booking: {}",
                        event.eventId(),
                        event.bookingId(),
                        exception
                );

            } else {

                log.info(
                        "Event published. EventId: {}, Topic: {}, " +
                                "Partition: {}, Offset: {}",
                        event.eventId(),
                        result.getRecordMetadata().topic(),
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset()
                );
            }
        });
    }
}
