package com.micro.booking_service.controller;

import com.micro.booking_service.kafka.event.BookingConfirmedEvent;
import com.micro.booking_service.kafka.producer.BookingEventProducer;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.support.SendResult;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/test/kafka")
public class KafkaProducerTestController {

    private final BookingEventProducer bookingEventProducer;

    public KafkaProducerTestController(
            BookingEventProducer bookingEventProducer) {

        this.bookingEventProducer = bookingEventProducer;
    }

    @PostMapping("/publish")
    public CompletableFuture<ResponseEntity<Map<String, Object>>>
    publishEvent() {

        BookingConfirmedEvent event =
                new BookingConfirmedEvent(

                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.fromString(
                                "11111111-1111-1111-1111-111111111111"
                        ),
                        UUID.fromString(
                                "22222222-2222-2222-2222-222222222222"
                        ),
                        "A1",
                        new BigDecimal("1200.00"),
                        Instant.now()
                );

        return bookingEventProducer
                .publishBookingConfirmedEvent(event)
                .thenApply(result -> {

                    Map<String, Object> response = Map.of(
                            "eventId", event.eventId(),
                            "bookingId", event.bookingId(),
                            "topic", result.getRecordMetadata().topic(),
                            "partition", result.getRecordMetadata().partition(),
                            "offset", result.getRecordMetadata().offset()
                    );

                    return ResponseEntity.ok(response);
                });
    }
}

