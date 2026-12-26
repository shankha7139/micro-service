package com.micro.booking_service.controller;

import com.micro.booking_service.dto.request.ConfirmBookingRequest;
import com.micro.booking_service.dto.request.HoldBookingRequest;
import com.micro.booking_service.dto.response.ConfirmBookingResponse;
import com.micro.booking_service.dto.response.HoldBookingResponse;
import com.micro.booking_service.service.BoookingService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    @Autowired
    private BoookingService bookingService ;

    @PostMapping("/hold")
    public ResponseEntity<HoldBookingResponse> holdSeat(@Valid @RequestBody HoldBookingRequest request){

        HoldBookingResponse response = bookingService.holdSeat( request ) ;

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response) ;

    }

    @PostMapping("/{bookingId}/confirm")
    public ResponseEntity<ConfirmBookingResponse> confirmBooking(
            @PathVariable UUID bookingId ,
            @RequestBody ConfirmBookingRequest request
            ){

        ConfirmBookingResponse response = bookingService.confirmBooking( bookingId , request ) ;

        System.out.println("Logging after the confirm booking service is called , response from service -"+response);

        if ("PAYMENT_PENDING".equals(response.status())) {

            return ResponseEntity
                    .accepted()
                    .body(response);
        }

        return ResponseEntity.ok(response);
    }

}
