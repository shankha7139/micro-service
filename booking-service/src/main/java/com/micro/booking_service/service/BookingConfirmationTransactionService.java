package com.micro.booking_service.service;

import com.micro.booking_service.dto.PaymentContext;
import com.micro.booking_service.dto.PaymentPreparation;
import com.micro.booking_service.dto.response.ConfirmBookingResponse;
import com.micro.booking_service.entity.Booking;
import com.micro.booking_service.entity.BookingStatus;
import com.micro.booking_service.entity.SeatInventory;
import com.micro.booking_service.entity.SeatStatus;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import org.springframework.context.ApplicationEventPublisher;
import com.micro.booking_service.kafka.event.BookingConfirmedEvent;

import java.awt.print.Book;
import java.time.Instant;
import java.util.UUID;

@Service
public class BookingConfirmationTransactionService {

    @Autowired
    private SeatInventoryRepository seatRepository ;
    @Autowired
    private BookingRepository bookingRepository ;

    private final ApplicationEventPublisher eventPublisher;


    public BookingConfirmationTransactionService(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }


    @Transactional
    public PaymentPreparation preparePayment(UUID bookingId , UUID userId){

        //Lock the seat inventory row (Reusable function)
        SeatInventory seat =  lockSeat(bookingId) ;

        //Find the Booking entity
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(()-> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "No Booking found with the requested booking id"
                )) ;

        //All the validations before processing the payment
        if(!booking.getUserId().equals(userId)){
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT ,
                    "The User id requested and the user Id in the booking doesnt match"
            ) ;
        }

        //If the booking has already been processed and we repeat the transaction that needs to be handled
        if (booking.getStatus() == BookingStatus.CONFIRMED
                || booking.getStatus() == BookingStatus.PAYMENT_PENDING
                || booking.getStatus() == BookingStatus.EXPIRED
                || booking.getStatus() == BookingStatus.PAYMENT_FAILED) {

            return new PaymentPreparation(
                    null,
                    mapToResponse(booking, seat)
            );

        }

        //If the Bookings current state is NOT Held then how can the booking be processed further
        if (booking.getStatus() != BookingStatus.HELD) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Booking cannot be confirmed"
            );
        }

        //Validate Seat ownership
        validateSeatOwnership(booking , seat);

        // Check expiry after acquiring the lock
        if (!seat.getHoldExpiresAt().isAfter(Instant.now())) {

            booking.setStatus(BookingStatus.EXPIRED);

            releaseSeat(seat);

            return new PaymentPreparation(
                    null,
                    mapToResponse(booking, seat)
            );
        }

        booking.setStatus(BookingStatus.PAYMENT_PENDING);

        PaymentContext context = new PaymentContext(
                booking.getId(),
                seat.getId(),
                booking.getUserId(),
                booking.getAmount()
        );

        return new PaymentPreparation(context, null);

    }

    @Transactional
    public ConfirmBookingResponse completePayment(UUID bookingId){

        System.out.println("In the Complete payment booking method");

        //Lock the Seat again before doing anything else
        SeatInventory seat = lockSeat(bookingId) ;
        //Retrieve the concerned Booking
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No Booking found for the requested Id"
                )) ;
        //Check if the requested booking is already confirmed then return the booking already
        if (booking.getStatus() == BookingStatus.CONFIRMED){
            return mapToResponse(booking,seat) ;
        }

        //If the booking status is not confirmed and the booking is not waiting for payment then something went wrong
        if (booking.getStatus() != BookingStatus.PAYMENT_PENDING){
            throw new IllegalStateException(" The booking is not waiting for payment , something went wrong ") ;
        }

        validateSeatOwnership(booking, seat);

        seat.setStatus(SeatStatus.SOLD);
        seat.setHeldByUserId(null);
        seat.setHoldExpiresAt(null);

        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(Instant.now());

        BookingConfirmedEvent event =
                new BookingConfirmedEvent(
                        UUID.randomUUID(),
                        booking.getId(),
                        booking.getUserId(),
                        seat.getId(),
                        seat.getSeatNumber(),
                        booking.getAmount(),
                        booking.getConfirmedAt()
                );

        //PUBLISH kafka event through application context event publisher
        //Which is later consumed in the listner class in the kafka listner
        //which is then explicitly published in the kafka topic . . . .
        //this could be done here as well by kafkaTemplate.send()
        //but we wait for the commit of the database to be complete as is the transaction is rolled back
        //due to payment failure then also the event will be published in the kafka topic ,
        //which we do not want
        //we wait for the spring to consume the event through bean maintained application context event publisher
        eventPublisher.publishEvent(event);

        return mapToResponse(booking, seat);

    }

    //This method will excecute only when the wallet service , deffinatively rejects a payment without commiting a database payment
    @Transactional
    public ConfirmBookingResponse failPayment(UUID bookingId){

        SeatInventory seat = lockSeat(bookingId) ;
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(()-> new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No Booking has been found for the requested booking Id"
                )) ;

        //Payment pehle se Fail hua hua hai toh Izzat se return maro
        if (booking.getStatus() == BookingStatus.PAYMENT_FAILED) {

            return mapToResponse(booking, seat);
        }

        //Agar Booking ko payment hi nai cahiye toh tum kya krega bhai
        if (booking.getStatus() != BookingStatus.PAYMENT_PENDING) {

            throw new IllegalStateException(
                    "Booking is not awaiting payment"
            );
        }

        validateSeatOwnership(booking, seat);

        //Deliberately set the Booking status to payment failed and release the held
        //from the seat inventory and release the lock
        booking.setStatus(BookingStatus.PAYMENT_FAILED);

        //Seat ko b jane de bhai please
        releaseSeat(seat);

        return mapToResponse(booking, seat);
    }

    private ConfirmBookingResponse mapToResponse(
            Booking booking,
            SeatInventory seat
    ) {

        return new ConfirmBookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getStatus().name(),
                booking.getConfirmedAt(),
                booking.getAmount()
        );
    }

    private void releaseSeat(SeatInventory seat) {

        seat.setStatus(SeatStatus.AVAILABLE);
        seat.setHeldByUserId(null);
        seat.setHoldExpiresAt(null);
    }

    private void validateSeatOwnership(
            Booking booking,
            SeatInventory seat
    ) {

        if (seat.getStatus() != SeatStatus.HELD
                || !booking.getUserId().equals(seat.getHeldByUserId())
                || seat.getHoldExpiresAt() == null) {

            throw new IllegalStateException(
                    "Booking and seat inventory are inconsistent"
            );
        }
    }

    //Reusable method as we need to lock the seat inventory row multiple times in the payment service implementation
    private SeatInventory lockSeat(UUID bookingId){
        UUID seatId = bookingRepository.findSeatIdByBookingId(bookingId)
                .orElseThrow(()->new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No seat found for the concerned booking"
                ));

        return seatRepository.findByIdForUpdate(seatId)
                .orElseThrow(()-> new ResponseStatusException(
                        HttpStatus.NOT_FOUND ,
                        "No Seat found for the requested Seat Id"
                )) ;
    }


}
