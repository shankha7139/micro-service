package com.micro.booking_service.service;

import com.micro.booking_service.dto.PaymentContext;
import com.micro.booking_service.dto.PaymentPreparation;
import com.micro.booking_service.dto.request.ConfirmBookingRequest;
import com.micro.booking_service.dto.request.HoldBookingRequest;
import com.micro.booking_service.dto.response.ConfirmBookingResponse;
import com.micro.booking_service.dto.response.HoldBookingResponse;
import com.micro.booking_service.dto.response.WalletErrorResponse;
import com.micro.booking_service.dto.response.WalletTransactionResponse;
import com.micro.booking_service.entity.*;
import com.micro.booking_service.lock.SeatLockManager;
import com.micro.booking_service.repository.BookingRepository;
import com.micro.booking_service.repository.SeatInventoryRepository;
import feign.FeignException;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import lombok.NoArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.awt.*;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class BoookingService {

    @Autowired
    private SeatInventoryRepository seatInventoryRepository ;
    @Autowired
    private BookingRepository bookingRepository ;
    @Autowired
    private BookingConfirmationTransactionService confirmationTransactionService ;
    @Autowired
    private WalletPaymentService walletPaymentService ;

    private final SeatLockManager seatLockManager;
    private final BookingTransactionService bookingTransactionService ;

    public BoookingService(SeatLockManager seatLockManager, BookingTransactionService bookingTransactionService) {
        this.seatLockManager = seatLockManager;
        this.bookingTransactionService = bookingTransactionService;
    }

    private final JsonMapper jsonMapper = new JsonMapper();

    //@Transactional // the booking and updation of the seat inventory should be a concurrent task
    //The Transactional anotation was removed because -
    //If we use the reenternet lock in this block with try and catch the finally block runs before the
    //Spring commits the transaction

//    To avoid it, we'll use a separate transactional method.
//    The outer method acquires the lock, calls the transactional method through a Spring bean proxy,
//    waits for its transaction to commit, and only then releases the lock.

    //Bhai @Transaction se already DB pe ek row me lock lagta hai
    //Ab tu @transaction method ke andar hi koi lock release kar dega toh dikkat hai na
    //isi liye wrapper method me lock lagao aur inner method ya service ko @Transactional declare kro
    // warna databse state aur FLUSH state match nai karega aur exception throw krega
    //Kyuki @transaction ka lock khulne aur commit hone se pehle tum lock release kar diye hoo ,
    //kya pata koi ake tumhari booking ko ched de so reccurring state and supposed db state will ot match
    //resulting in eception //
    public HoldBookingResponse holdSeat(@Valid HoldBookingRequest request) {

        //Reenterent Lock can prevent Race condition from happening in a single Instance of a Service or a Single JVM
        //Consider there are multiple instances of a single microservice
        //Both the renterenet locks are accuiered as both are runniig on different JVMs and there is No Shared Heap memory to prevent the unique locking of a resource

        //REENTERNET LOCK MECHANISM [ COMMENTING BECAUSE THE transaction class has PESSIMESTIC LOCK LOGIC NOW ]
//
//        ReentrantLock lock = seatLockManager.getLock(request.seatId());
//
//        System.out.println(request.userId() + " : Waiting for lock");
//
//        lock.lock();
//
//        try {
//            System.out.println(request.userId() + " : Lock acquired");
//            return bookingTransactionService.holdSeatInTransaction(request);
//        } finally {
//            lock.unlock();
//        }
        try {
            return bookingTransactionService
                    .holdSeatInTransaction(request);

        } catch (DataIntegrityViolationException ex) {
            if (isIdempotencyConflict(ex)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key already used for another booking"
                );
            }
            throw ex;
        }
    }

    public HoldBookingResponse toResponse(Booking booking){
        SeatInventory seat = booking.getSeat() ;

        return new HoldBookingResponse(
                booking.getId() ,
                seat.getId() ,
                seat.getSeatNumber() ,
                booking.getStatus().name() ,
                seat.getHoldExpiresAt(),
                booking.getAmount()
        ) ;
    }

    //Before disintegrating the service into multiple Transactionalable service this was @Transactional method
    public ConfirmBookingResponse confirmBooking(UUID bookingId, ConfirmBookingRequest request) {

        //LOCAL TRANSACTION - SAME SERVICE CALL ( NO CROSS SERVICE cpmmunication here )
        PaymentPreparation preparation = confirmationTransactionService.preparePayment(bookingId  , request.userId()) ;

        System.out.println(" Preparation of the payment from Local method call =  "+preparation);
        //Where does this existing response method of rthe preparation come from ?????
        if(preparation.requiresPayment() == false){
            return preparation.existingResponse();
        }

        PaymentContext context = preparation.paymentContext() ;
        WalletTransactionResponse payment ;

        //SAGA
        try {
            //REMOTE CALL 1 - WALLET TRANSACTION CALL - - - - - -
            payment = walletPaymentService.debitWallet(
                    context.bookingId() ,
                    context.userId() ,
                    context.amount()
            ) ;

            System.out.println("the debit is success full as the wallet transaction and the wallet gets updated");
            System.out.println("Response from remote function call" + payment );

        }catch (FeignException e){
            if (isInsufficientBalance(e)){
                return confirmationTransactionService.failPayment(context.bookingId()) ;
            }
            System.out.println("In the insufficient balance exception handling method .");
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE ,
                    "The cause of the failure of the service is uncertain  . Booking is still pending"
            ) ;
        }

        validatePaymentResponse(context , payment);

        return confirmationTransactionService.completePayment(context.bookingId()) ;

        //------------------    BEFORE INTERSERVICE INTEGRATION WAS DONE -----------------------------------------------

        //Retrieve only the seat Id related to the requested Booking
//        UUID seatId = bookingRepository.findSeatIdByBookingId(bookingId)
//                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND , "No Booking found")) ;
//
//        //if the seat is found then acquire the pessimistic lock on the seat row
//        SeatInventory seat = seatInventoryRepository.findByIdForUpdate(seatId)
//                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND , "No seat found")) ;
//
//        //Retrieve the Current Booking State
//        Booking booking = bookingRepository.findById(bookingId)
//                .orElseThrow(()-> new ResponseStatusException(HttpStatus.NOT_FOUND , "Booking not Found"));
//
//
//
//        //If booking exists then check that the booking belongs to the Requested User Id ,
//        //as a user should be able to confirm only his/her booking .
//        if( ! booking.getUserId().equals(request.userId()) ){
//            throw  new ResponseStatusException(
//                    HttpStatus.FORBIDDEN ,
//                    "The Booking does not belong to the requested User"
//            ) ;
//        }
//
//        //Booking must be in HELD state as expired of failed booking cant be proceeded with
//        if (booking.getStatus() != BookingStatus.HELD) {
//            throw new ResponseStatusException(
//                    HttpStatus.CONFLICT, "Booking is not in HELD state"
//            );
//        }
//
//        //Validate Seat Status and Ownership
//        if (seat.getStatus() != SeatStatus.HELD
//            || !booking.getUserId().equals(seat.getHeldByUserId())
//            || seat.getHoldExpiresAt() == null ){
//
//            throw new IllegalStateException("Inconsistent Hold State for booking : " + bookingId) ;
//        }
//
//        //Capture current time after acquiring the lock
//        Instant now = Instant.now();
//        // Handle expired booking
//        if (!seat.getHoldExpiresAt().isAfter(now)) {
//
//            booking.setStatus(BookingStatus.EXPIRED);                   //Dirty checking
//
//            seat.setStatus(SeatStatus.AVAILABLE);
//            seat.setHeldByUserId(null);
//            seat.setHoldExpiresAt(null);                                //Dirty Checking
//
//            return new ConfirmBookingResponse(
//                    booking.getId(),
//                    seat.getId(),
//                    seat.getSeatNumber(),
//                    booking.getStatus().name(),
//                    null ,
//                    booking.getAmount()
//            );
//        }
//
//
//        //Now we are Ready to Confirm booking and lock the seat to the user if the payment proceeds within the expiry time
//        seat.setStatus(SeatStatus.SOLD);
//        seat.setHeldByUserId(null);
//        seat.setHoldExpiresAt(null);
//
//        booking.setStatus(BookingStatus.CONFIRMED);
//        booking.setConfirmedAt(Instant.now());
//
//        return new ConfirmBookingResponse(
//                booking.getId(),
//                seat.getId(),
//                seat.getSeatNumber(),
//                booking.getStatus().name(),
//                booking.getConfirmedAt() ,
//                booking.getAmount()
//        );

        //------------------------------------  BEFORE THE INTERSERVICE INTEGRATION WAS DONE----------------------------

    }

    //Another helper function defined to check the booking context and payment context are valid or not
    private void validatePaymentResponse(PaymentContext context,WalletTransactionResponse payment){
        System.out.println("Payment Context: " + context);
        System.out.println("Wallet Response: " + payment);

        if (payment != null) {

            System.out.println("Transaction ID: "
                    + payment.transactionId());

            System.out.println("Reference match: "
                    + context.bookingId().equals(payment.referenceId()));

            System.out.println("User match: "
                    + context.userId().equals(payment.userId()));

            System.out.println("Transaction type: "
                    + payment.transactionType());

            System.out.println("Expected amount: "
                    + context.amount());

            System.out.println("Received amount: "
                    + payment.amount());

            System.out.println("Transaction type match: "
                    + (payment.transactionType() == TransactionType.DEBIT));
        }

        if (payment == null
                || payment.transactionId() == null
                || !context.bookingId().equals(payment.referenceId())
                || !context.userId().equals(payment.userId())
                || payment.transactionType() != TransactionType.DEBIT
                || payment.amount() == null
                || context.amount().compareTo(payment.amount()) != 0) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment response could not be verified"
            );
        }
    }

    //Main aim of this private message is to handle idempotency exception
    //Consider Request 1 - instance - 8081 , user1 , key101 , seat to lock  - a2
    //Consider Request 2 - instance - 8082 , user1 , key101 , seat to lock  - b3
    //These cases passes both the idempotency tests in the Booking transaction method .
    //suppose the req1 is processed first , then a successfull booking is created against that user with the idempotency key
    //now req2 reaches to db as it passses all the tests ( Both idempotency checks and seat availability test in the booking service  )
    //Now when saving the booking we see that same user with the key already exists so due to unique constraints error it fails to save .
    //See the case should fail But not in a way it is failing .....
    //to handle the exception we write this private method .

//    Our database constraint uk_user_idempotency rejects one transaction, but the rejected request may receive HTTP 500 instead of HTTP 409.
    private boolean isIdempotencyConflict(Throwable ex){
        //After the exception occurs the exception travels -> postgreSQL - > postgreSQL driver -> Hibernate -> Spring entities
        Throwable cause = ex ;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation ){
                if ("uk_user_idempotency".equals(violation.getConstraintName())){
                    return true ;
                }
            }
            cause = cause.getCause() ;
        }
        return false ;
    }

    private boolean isInsufficientBalance(
            FeignException exception
    ) {

        if (exception.status() != 409) {
            return false;
        }

        try {

            WalletErrorResponse error = jsonMapper.readValue(
                    exception.contentUTF8(),
                    WalletErrorResponse.class
            );

            return error != null
                    && "INSUFFICIENT_BALANCE".equals(error.code());

        } catch (Exception parsingException) {

            return false;
        }
    }
}
