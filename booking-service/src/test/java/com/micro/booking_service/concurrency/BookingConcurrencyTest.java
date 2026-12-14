package com.micro.booking_service.concurrency;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class BookingConcurrencyTest {

    private final HttpClient httpClient = HttpClient.newHttpClient() ;
    private static final String URL = "http://localhost:8081/api/bookings/hold";

    @Test
    void shouldTestConcurrentSeatBooking() throws Exception {

        //Creating 2 threads to execute our two concurrent requests at the same time
        ExecutorService executor = Executors.newFixedThreadPool(2) ;

        // Starting gate - Opens and both the threads in the thread pool are executed at the same time defining the purpose of this test class
        CountDownLatch startSignal = new CountDownLatch(1);

        //Sending the actual requests .
        try{

            Future<HttpResponse<String>> userA =
                    executor.submit(() -> {
                        startSignal.await();
                        return sendHoldRequest(
                                "11111111-1111-1111-1111-111111111111",
                                "concurrency-test-A"
                        );
                    });

            Future<HttpResponse<String>> userB =
                    executor.submit(() -> {
                        startSignal.await();
                        return sendHoldRequest(
                                "33333333-3333-3333-3333-333333333333",
                                "concurrency-test-B"
                        );
                    });

            //Release Both Threads as the entry gate has been opened
            startSignal.countDown();

            //Wait and recieve both the responses from the server
            HttpResponse<String> responseA = userA.get();
            HttpResponse<String> responseB = userB.get();

            System.out.println("User A: " +
                    responseA.statusCode() + " " + responseA.body());

            System.out.println("User B: " +
                    responseB.statusCode() + " " + responseB.body());

        } finally {
            executor.shutdown();
        }

    }

    private HttpResponse<String> sendHoldRequest(String userId , String idempotencyKey) throws Exception {
        String requestBody = """
                {
                    "seatId": "22222222-2222-2222-2222-222222222222",
                    "userId": "%s",
                    "idempotencyKey": "%s"
                }
                """.formatted(userId, idempotencyKey);

        HttpRequest request = HttpRequest.newBuilder().
                uri(URI.create(URL))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        return httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

}
