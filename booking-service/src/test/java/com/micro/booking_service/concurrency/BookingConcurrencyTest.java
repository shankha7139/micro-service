package com.micro.booking_service.concurrency;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class BookingConcurrencyTest {

    private static final String URL_A =
            "http://localhost:8081/api/bookings/hold";

    private static final String URL_B =
            "http://localhost:8082/api/bookings/hold";

    private static final String SEAT_ID =
            "22222222-2222-2222-2222-222222222222";

    private static final String USER_A =
            "11111111-1111-1111-1111-111111111111";

    private static final String USER_B =
            "33333333-3333-3333-3333-333333333333";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Test
    void testConcurrentBookingAcrossInstances() throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        try {

            Callable<HttpResponse<String>> taskA = () -> {

                readyLatch.countDown();
                startLatch.await();

                return sendRequest(
                        URL_A,
                        USER_A,
                        "concurrency-test-A"
                );
            };

            Callable<HttpResponse<String>> taskB = () -> {

                readyLatch.countDown();
                startLatch.await();

                return sendRequest(
                        URL_B,
                        USER_B,
                        "concurrency-test-B"
                );
            };

            Future<HttpResponse<String>> futureA =
                    executor.submit(taskA);

            Future<HttpResponse<String>> futureB =
                    executor.submit(taskB);

            // Wait until both threads are ready
            assertTrue(
                    readyLatch.await(5, TimeUnit.SECONDS),
                    "Threads failed to become ready"
            );

            System.out.println("Starting concurrent requests...");

            long startTime = System.currentTimeMillis();

            // Release both threads
            startLatch.countDown();

            HttpResponse<String> responseA =
                    futureA.get(60, TimeUnit.SECONDS);

            HttpResponse<String> responseB =
                    futureB.get(60, TimeUnit.SECONDS);

            long endTime = System.currentTimeMillis();

            System.out.println("\n========== RESULTS ==========");

            System.out.println("User A - Instance 8081");
            System.out.println("Status: " + responseA.statusCode());
            System.out.println("Body: " + responseA.body());

            System.out.println("\nUser B - Instance 8082");
            System.out.println("Status: " + responseB.statusCode());
            System.out.println("Body: " + responseB.body());

            System.out.println("\nTotal execution time: "
                    + (endTime - startTime) + " ms");

            System.out.println("=============================");

            int statusA = responseA.statusCode();
            int statusB = responseB.statusCode();

            boolean lockingSuccessful =
                    (statusA == 201 && statusB == 409)
                            ||
                            (statusA == 409 && statusB == 201);

            assertTrue(
                    lockingSuccessful,
                    "Expected one 201 and one 409, but received: "
                            + statusA + " and " + statusB
            );

            System.out.println("Pessimistic locking test PASSED");

        } finally {
            executor.shutdownNow();
        }
    }

    private HttpResponse<String> sendRequest(
            String url,
            String userId,
            String idempotencyKey
    ) throws Exception {

        String requestBody = """
                {
                    "seatId": "%s",
                    "userId": "%s",
                    "idempotencyKey": "%s"
                }
                """.formatted(
                SEAT_ID,
                userId,
                idempotencyKey
        );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(45))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        long start = System.currentTimeMillis();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        long duration = System.currentTimeMillis() - start;

        System.out.println(
                "User: " + userId
                        + " | Port: " + URI.create(url).getPort()
                        + " | Status: " + response.statusCode()
                        + " | Duration: " + duration + " ms"
        );

        return response;
    }
}