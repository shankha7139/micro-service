# SeatRush — Codex context handover

**Snapshot:** 23 December 2026. Development explicitly halted by the user at Phase 10.4.6. This is a conversation-derived handover, not a repository audit. Codex already has the repository; inspect it to reconcile actual code, migrations, dependencies and signatures with this history. Do not implement new features merely because they appear in this document.

## 1. Reading guide and current checkpoint

Status terminology: **Confirmed** means the user reported implementation or a successful test; **Reported** means implementation was reported but detailed test evidence is unavailable; **Proposed** means code/design was discussed but not verified; **Deferred** means deliberately postponed; **Unresolved** means an observed issue has no verified resolution. All sample database states and test outputs below are illustrative unless explicitly described as observed. Historical phase numbering evolved; retain known numbers rather than inventing missing ones. Earlier design documents and initial roadmaps are not authoritative for current ports or implementation order.

**Immediate blocker:** Phase 10.4.6 first confirmation request returned Service Unavailable; retry returned an existing booking response via `preparation.existingResponse()`. Exact HTTP body, exception, booking status and wallet ledger have not been supplied. Do not assume the retry confirmed payment. Most likely the first local transaction committed PAYMENT_PENDING and the retry skipped Feign, but this is a hypothesis. Development is paused at the user's request. Resume diagnosis only when instructed.

## 2. Product, architecture and learning objectives

SeatRush is a flash-sale concert ticket booking platform intended to demonstrate concurrency, distributed transactions and production-style Spring microservices. User wants to reproduce unsafe behavior before applying fixes, understand every implementation detail, and test with multiple JVMs. Target discussed: 10,000 requests for 100 seats, exactly 100 sold, no duplicate debits, negative balances, stuck holds or unreconciled payments. This target has NOT been demonstrated. Earlier baseline roadmap mentioned 500 concurrent requests; actual reported concurrency experiments were smaller.

| Component | Current conversation status |
|---|---|
| Booking Service | Core implemented; payment integration in progress |
| Wallet Service | Core create/get/credit/debit/refund implemented |
| Eureka discovery-server | Running, two instances of each business service registered |
| API Gateway | Planned, port 8080 |
| Auth / Keycloak, JWT, Spring Security | Planned for SeatRush; prior separate Keycloak learning is not implementation evidence |
| Event Service | Planned concert and seat-map CRUD |
| User Service | Planned |
| Notification Service | Planned BookingConfirmed event consumption |
| Kafka | Planned events and transactional outbox |
| Redis | Planned caching/rate limiting |
| RabbitMQ | Discussed generically; no SeatRush implementation confirmed |

Java 21, Maven, Spring Boot, Spring Data JPA/Hibernate, PostgreSQL 17, Flyway, Docker Compose, Postman, Eureka, OpenFeign, Spring Cloud LoadBalancer, Resilience4j. Boot 4 was inferred from Hibernate 7.4 and dependency behavior; verify actual versions and Spring Cloud BOM in repository. Database per service; UUID references across service boundaries are not cross-database foreign keys. Wallet validates financial data; Booking validates ownership, booking status and price. Avoid circular synchronous dependencies. Current user IDs are client-supplied development inputs, not authenticated identities. Gateway and service-to-service authentication remain pending.

### Current runtime topology

| Process | Port |
|---|---:|
| PostgreSQL | 5432 |
| discovery-server | 8761 |
| booking-service instance 1 / 2 | 8081 / 8082 |
| wallet-service instance 1 / 2 | 8083 / 8084 |

Earlier design files used other port assignments; current tested topology above supersedes them. Each JVM has independent heap, thread pool, connection pool, discovery cache, circuit breaker and scheduler. Instances of one service share its database. Internal Feign calls go directly to discovered Wallet instances, not through Gateway.

## 3. Infrastructure and initial Booking schema

**Confirmed:** Docker PostgreSQL set up; `booking` and `wallet` databases exist; Booking project imported. Container name discussed `seatrush-postgres`, development database credentials `seatrush` / `seatrush`. These are local development settings, not production secrets.

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/booking
spring.datasource.username=seatrush
spring.datasource.password=seatrush
spring.datasource.hikari.maximum-pool-size=10
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
```

Hikari max 10 means up to ten DB connections per JVM, not ten HTTP requests; four service JVMs can collectively have up to 40 connections with this setting. `ddl-auto=validate` validates mapping against schema rather than changing it; Flyway owns schema. `open-in-view=false` prevents persistence context extending through web response rendering; lazy entities must be mapped inside a transaction.

Package `com.micro.booking_service`; entities `SeatInventory`, `Booking`; repositories `SeatInventoryRepository`, `BookingRepository`; enums `SeatStatus {AVAILABLE, HELD, SOLD}`, initial `BookingStatus {HELD, CONFIRMED, EXPIRED, CANCELLED, PAYMENT_FAILED}`, later PAYMENT_PENDING proposed/used in integration.

Initial Flyway V1 schema (exact file suffix not verified):

- `seat_inventory`: `id` UUID PK, `event_id`, `seat_number`, `status`, `held_by_user_id`, `hold_expires_at`, `created_at`; unique `(event_id, seat_number)`; indexes for event/status and expiry.
- `bookings`: `id` UUID PK, `seat_id` FK to inventory, `user_id`, `status`, `idempotency_key`, `created_at`, `confirmed_at`; unique `(user_id,idempotency_key)` named `uk_user_idempotency` in discussed exception handling; indexes for user and active seat.
- `Booking` has lazy ManyToOne to `SeatInventory`. No cross-service FK for event or user.
- `@Version` initially considered/present, deliberately removed to reproduce double booking. Optimistic locking intentionally skipped later.

SeatInventory represents current physical availability, Booking represents historical user attempts. AVAILABLE seat has null holder and expiry; SOLD seat also clears temporary holder and expiry; buyer identity remains in CONFIRMED booking. A booking is inserted at hold time to track the reservation, idempotency and lifecycle, not only after payment succeeds.

### API and DTO contracts

```java
public record HoldBookingRequest(@NotNull UUID seatId, @NotNull UUID userId, @NotBlank String idempotencyKey) {}
public record ConfirmBookingRequest(@NotNull UUID userId) {}
// After Phase 10.4.1 pricing:
public record HoldBookingResponse(UUID bookingId, UUID seatId, String seatNumber, String status, Instant holdExpiresAt, BigDecimal amount) {}
public record ConfirmBookingResponse(UUID bookingId, UUID seatId, String seatNumber, String status, Instant confirmedAt, BigDecimal amount) {}
```

`POST /api/bookings/hold` returns 201; `POST /api/bookings/{bookingId}/confirm` originally 200, proposed 202 for PAYMENT_PENDING during payment integration. Earlier `GET /api/v1/events/{eventId}/seats` was mentioned as a next endpoint; implementation not confirmed. No confirmed cancellation API.

## 4. Early concurrency experiments (Phases 1–6)

Original planning numbered phases differently (unsafe baseline, JVM lock, DB lock, deadlocks, JWT, rate limiter, reliability); later actual progression was unsafe booking, ReentrantLock, pessimistic DB lock, optimistic skipped, booking hardening. Exact intermediate phase labels unavailable; do not infer them.

### Unsafe baseline — observed failures

Two users attempted same seat. With active unique index, one returned 201 and another 500 with `ERROR: duplicate key value violates unique constraint "uk_active_booking_seat" ... Key (seat_id)=(2222…) already exists.` With protection removed for experiment, both returned 201, two HELD bookings existed, and holder could end up as User B (last writer). This demonstrated lost update/double booking. Sequential baseline 201 then 409. User asked why holder was 3333… rather than 1111…: both requests read available, both wrote, later update overwrote holder; request arrival does not guarantee execution order.

Also observed `Could not initialize proxy [com.micro.booking_service.entity.SeatInventory#22222222-2222-2222-2222-222222222222] - no session` (`LazyInitializationException`, Hibernate 7.4.15.Final in stack). Explanation: lazy proxy accessed outside persistence context; DTO mapping inside transaction avoids this. Exact final patch not independently available.

### ReentrantLock — confirmed experiment

`SeatLockManager` used `ConcurrentHashMap<UUID, ReentrantLock>` keyed by seat. Outer nontransactional `BookingService` acquires lock, invokes separate transactional bean, unlocks after proxy returns (commit completed). Single JVM test one 201/one 409. JVM locks do not coordinate across instances. Removed from active booking flow after DB lock adopted. Do not confuse JVM mutex with DB transaction lock.

### Pessimistic locking — confirmed

`SeatInventoryRepository.findByIdForUpdate` uses `@Lock(LockModeType.PESSIMISTIC_WRITE)` with JPQL. Hibernate translates to PostgreSQL row locking (FOR UPDATE or dialect-appropriate equivalent); user asked why SQL not written explicitly. Two-instance tests and temporary 10-second delay demonstrated waiting; delay removed. Lock released at transaction commit/rollback, not save/flush or method body return. Normal MVCC reads may see last committed version; competing updates/locking reads wait. READ COMMITTED uses statement snapshots. CPU scheduling/epoch discussion: no guarantee that earlier arrival wins; database lock scheduling and OS scheduling differ, epoch timestamps are not automatic ordering guarantees.

```sql
SELECT pid,state,wait_event_type,wait_event,pg_blocking_pids(pid) AS blocked_by,query
FROM pg_stat_activity WHERE datname='booking' AND pid<>pg_backend_pid();
```

`@Transactional` proxy and self-invocation discussed: use separate beans for boundaries, REQUIRED joins ambient transaction, REQUIRES_NEW suspends outer transaction. Waiting transactions occupy connections. Optimistic locking deferred by user because pessimistic locking in place; deadlock and lock timeout advanced tests deferred.

### Phase 6.1 — database uniqueness hardening

Partial unique index restored/tested after race experiment (migration V3 proposed; original design mentioned V2, verify actual migration history):

```sql
CREATE UNIQUE INDEX uk_active_booking_seat ON bookings(seat_id)
WHERE status IN ('HELD','CONFIRMED');
```

Index is on seat_id, not `(seat_id,status)`. Only rows matching predicate participate. Historical EXPIRED/CANCELLED/PAYMENT_FAILED rows can coexist. Concurrent conflicting insert waits for competing transaction outcome; commit causes uniqueness failure, rollback may allow insertion. This does not enforce legal transitions or cross-table holder consistency. Later PAYMENT_PENDING added to predicate.

### Hold and idempotency — confirmed solved

`BookingTransactionService.holdSeatInTransaction` transactional flow:
1. `BookingRepository.findByUserIdAndIdempotencyKey` fast path.
2. Existing result handled by `handleExistingBooking`; different seat with same user/key → 409.
3. Lock seat via `findByIdForUpdate`; missing → 404.
4. Repeat user/key lookup after lock: a waiting request may now see committed winner under READ COMMITTED.
5. Require AVAILABLE else 409; set HELD, holder, expiry `Instant.now().plus(2 minutes)`; insert Booking HELD with user, seat, key; after pricing snapshot amount.
6. Map response inside transaction.

Same user/key/seat returns same booking ID and current status; different users can use same key independently. Same key on different seat is rejected. Expired booking replay returns historical EXPIRED; new hold requires fresh key. Hold response expiry populated only when booking HELD and holder matches. Potential stale unlocked fast path and timestamp not checked there were noted, not resolved.

Cross-seat same user/key concurrency: DB unique constraint catches race. Outer nontransactional `BookingService.holdSeat` catches `DataIntegrityViolationException` after proxy rollback, traverses causes for Hibernate `ConstraintViolationException` name `uk_user_idempotency`, maps to 409, rethrows unrelated violations. User chose simplified handling rather than `recoverExistingBooking`. Specific cross-seat race tests not confirmed.

### Confirmation before wallet integration

Original transactional `BookingService.confirmBooking`: scalar `BookingRepository.findSeatIdByBookingId` lookup → lock seat → load Booking → validate user (403), HELD status (409 otherwise), seat HELD/holder/expiry consistency. Check `Instant.now()` after lock. Expired: set EXPIRED, seat AVAILABLE, clear holder/expiry, return normal response to commit (throwing unchecked exception would roll back). Otherwise set SOLD, clear holder/expiry, set CONFIRMED and confirmedAt. Scheduler-already-expired returned 409 in earlier version, while confirm-detected expiry returned 200 EXPIRED. User reported general completion; detailed confirm-vs-expiry tests not confirmed. Scalar lookup avoids loading stale entity before lock; common seat-first ordering reduces deadlocks.

### Automatic expiry — confirmed working

Time passing alone does not mutate database. `@EnableScheduling`, fixed delay 5000 ms. Initial batch lock query `findExpiredSeatsForUpdate` used FOR UPDATE SKIP LOCKED; batch transaction could roll back first three seats if fourth failed. User requested independent success. Revised design:

- `SeatInventoryRepository.findExpiredSeatIds(int batchSize)` selects expired HELD IDs ordered by `hold_expires_at,id` LIMIT batchSize.
- `findExpiredSeatForUpdate(UUID seatId)` selects expired HELD row with `FOR UPDATE SKIP LOCKED`.
- `BookingExpiryTransactionService.expireSeat(UUID)` annotated `@Transactional(propagation=REQUIRES_NEW)`; returns false if no locked row; finds HELD booking via `findBySeat_IdAndStatus`; validates holder; sets booking EXPIRED, seat AVAILABLE, clears holder/expiry; returns true.
- `BookingExpiryService.expireBatch(int)` nontransactional, loops IDs, invokes worker in separate bean, counts successful commits, catches/logs per-seat failures. Scheduler catches batch errors and logs successful count.

Two schedulers can select same candidate IDs; SKIP LOCKED and revalidation prevent double processing, not guarantee equal distribution. Avoid outer batch locks. Poison rows may starve later candidates; monitoring/backoff deferred. PostgreSQL CURRENT_TIMESTAMP is transaction-start time vs Java Instant.now; clock differences noted. Tests deferred: two schedulers, fourth-of-five failure, confirm vs expiry, old confirm after rehold, confirm waits beyond deadline.

### Development test IDs

Seat `22222222-2222-2222-2222-222222222222`; User A `11111111-1111-1111-1111-111111111111`; User B `33333333-3333-3333-3333-333333333333`. `BookingConcurrencyTest.java` standalone JUnit 5 HttpClient, two threads, ready/start CountDownLatch, URLs 8081/8082, expected 201/409; run `./mvnw -Dtest=BookingConcurrencyTest test`. Earlier dev reset deleted booking rows then cleared seat; DO NOT blindly delete booking history after financial integration.

## 5. Phase 7 — Wallet Service

### 7.1–7.3 design, setup, entities and repositories

Simulated wallet credit, no real payment gateway. One INR wallet per user. Single-wallet ledger, not double-entry accounting. Balance update and ledger insert atomic in local transaction. Refund is a new compensating ledger row, not rollback of a committed debit. Append-only by application convention.

Package `com.micro.wallet_service`; Spring Initializr Maven Java 21, Spring Web, JPA, PostgreSQL, Validation, Flyway, Actuator, `flyway-database-postgresql` managed dependency. Properties:

```properties
spring.application.name=wallet-service
server.port=8083
spring.datasource.url=jdbc:postgresql://localhost:5432/wallet
spring.datasource.username=seatrush
spring.datasource.password=seatrush
spring.datasource.hikari.maximum-pool-size=10
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.show-sql=true
spring.jpa.open-in-view=false
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
management.endpoints.web.exposure.include=health,info
```

`V1__create_wallet_schema.sql` discussed schema:

```sql
CREATE TABLE wallets (
 id UUID PRIMARY KEY,user_id UUID NOT NULL,
 balance NUMERIC(19,2) NOT NULL DEFAULT 0.00,
 currency VARCHAR(3) NOT NULL DEFAULT 'INR',
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT uk_wallet_user UNIQUE(user_id),
 CONSTRAINT chk_wallet_balance CHECK(balance>=0)
);
CREATE TABLE wallet_transactions (
 id UUID PRIMARY KEY,wallet_id UUID NOT NULL,
 transaction_type VARCHAR(20) NOT NULL,amount NUMERIC(19,2) NOT NULL,
 balance_before NUMERIC(19,2) NOT NULL,balance_after NUMERIC(19,2) NOT NULL,
 reference_id UUID NOT NULL,idempotency_key VARCHAR(100) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT fk_transaction_wallet FOREIGN KEY(wallet_id) REFERENCES wallets(id),
 CONSTRAINT chk_transaction_type CHECK(transaction_type IN ('CREDIT','DEBIT','REFUND')),
 CONSTRAINT chk_transaction_amount CHECK(amount>0),
 CONSTRAINT chk_transaction_balances CHECK(balance_before>=0 AND balance_after>=0),
 CONSTRAINT chk_transaction_calculation CHECK(
 (transaction_type='DEBIT' AND balance_after=balance_before-amount)
 OR (transaction_type IN ('CREDIT','REFUND') AND balance_after=balance_before+amount)),
 CONSTRAINT uk_wallet_idempotency UNIQUE(wallet_id,idempotency_key)
);
CREATE INDEX idx_transaction_wallet_created ON wallet_transactions(wallet_id,created_at DESC);
CREATE INDEX idx_transaction_reference ON wallet_transactions(reference_id);
```

`Wallet` UUID generated via GenerationType.UUID, userId unique, BigDecimal balance precision19 scale2, currency INR, Instant createdAt/updatedAt, @PrePersist and @PreUpdate. `WalletTransaction` UUID generated, lazy ManyToOne Wallet, `TransactionType {CREDIT,DEBIT,REFUND}` enum STRING, amount/balanceBefore/balanceAfter BigDecimal, referenceId, idempotencyKey, createdAt updatable=false. No wallet collection. NUMERIC(19,2) permits 17 integer and 2 fractional digits; DTO rejects excessive scale. Reference is business ID, key identifies logical operation; no FK to Booking DB. Per-row arithmetic constraints do not reconcile whole ledger.

```java
public interface WalletRepository extends JpaRepository<Wallet,UUID> {
 Optional<Wallet> findByUserId(UUID userId);
 boolean existsByUserId(UUID userId);
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 @Query("SELECT w FROM Wallet w WHERE w.userId = :userId")
 Optional<Wallet> findByUserIdForUpdate(@Param("userId") UUID userId);
}
```

`WalletTransactionRepository` methods:
- `findByWallet_IdAndIdempotencyKey(UUID walletId,String idempotencyKey)` → Optional<WalletTransaction>
- `existsByWallet_IdAndReferenceIdAndTransactionType(UUID walletId,UUID referenceId,TransactionType transactionType)` → boolean
- `findByWallet_IdAndReferenceIdAndTransactionType(UUID walletId,UUID referenceId,TransactionType transactionType)` → Optional<WalletTransaction>

```java
public record CreateWalletRequest(@NotNull UUID userId) {}
public record WalletResponse(UUID walletId,UUID userId,BigDecimal balance,String currency,Instant createdAt,Instant updatedAt) {}
public record WalletTransactionRequest(@NotNull UUID userId,
 @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount,
 @NotNull UUID referenceId,@NotBlank @Size(max=100) String idempotencyKey) {}
public record WalletTransactionResponse(UUID transactionId,UUID walletId,UUID userId,
 TransactionType transactionType,BigDecimal amount,BigDecimal balanceBefore,BigDecimal balanceAfter,
 UUID referenceId,Instant createdAt) {}
```

### 7.4–7.6 — create/get/credit/debit (confirmed working)

`WalletController` base `/api/wallets`: POST root create 201; GET `/{userId}` 200; POST `/credit`, `/debit`, `/refund` 201, `@Valid` DTO. `WalletService.createWallet` transactional checks exists → 409, creates zero INR wallet; concurrent create loser may 500, deferred. `getWallet` readOnly transaction, missing 404. Financial methods lock wallet, calculate before/after, set balance, save ledger, map response. Dirty checking persists balance; no explicit wallet save required. Debit insufficient balance originally 409 `Insufficient wallet balance`; no successful ledger row on rejection. Credit is insecure simulated top-up for dev. No currency input. Balance overflow and duplicate top-up reference handling deferred.

### 7.7 — pessimistic wallet lock

User applied lock to financial mutations; explicitly skipped concurrency experiment because Booking locking already tested. Proposed unsafe test: two debits of 800 from 1000 both 201, balance 200 with inconsistent ledger; locked expected one 201, one 409, final 200. Not actual test results. GET normal read.

```sql
SELECT w.user_id,w.balance AS actual_balance,
COALESCE(SUM(CASE WHEN t.transaction_type IN ('CREDIT','REFUND') THEN t.amount
WHEN t.transaction_type='DEBIT' THEN -t.amount ELSE 0 END),0) AS expected_balance
FROM wallets w LEFT JOIN wallet_transactions t ON w.id=t.wallet_id
GROUP BY w.id,w.user_id,w.balance;
```

### 7.8 — financial idempotency (confirmed implemented)

Lock wallet FIRST, then lookup key, before checking balance. Unlike Booking's unlocked fast path, no second lookup needed. Exact replay returns original transaction ID and historical balances (201); changed amount/ref/type → 409. Failed attempts not persisted, so insufficient balance retry could succeed after credit. `handleExistingTransaction`:

```java
private WalletTransactionResponse handleExistingTransaction(
 WalletTransaction existingTransaction, WalletTransactionRequest request, TransactionType expectedType) {
 boolean sameAmount=existingTransaction.getAmount().compareTo(request.amount())==0;
 boolean sameReference=existingTransaction.getReferenceId().equals(request.referenceId());
 boolean sameTransactionType=existingTransaction.getTransactionType()==expectedType;
 if(!sameAmount||!sameReference||!sameTransactionType)
  throw new ResponseStatusException(HttpStatus.CONFLICT,"Idempotency key already used for a different transaction");
 return mapToTransactionResponse(existingTransaction);
}
```

V2 proposed/implemented reference protection:

```sql
CREATE UNIQUE INDEX uk_wallet_debit_reference ON wallet_transactions(wallet_id,reference_id)
WHERE transaction_type='DEBIT';
```

After key lookup, `existsByWallet_IdAndReferenceIdAndTransactionType` rejects new key for same debit reference with 409 `Payment already processed for this reference`. User asked why repository update needed: key lookup alone misses new key, repo gives clean business error, index guarantees integrity. Common wallet lock serializes. Scope is per wallet, not globally across wallets. Detailed test matrix not confirmed.

### 7.9 — refund (user confirmed works)

V3:
```sql
CREATE UNIQUE INDEX uk_wallet_refund_reference ON wallet_transactions(wallet_id,reference_id)
WHERE transaction_type='REFUND';
```

`WalletService.refundWallet` transactional: lock wallet or 404; lookup key and replay via `handleExistingTransaction(...,REFUND)`; lookup original DEBIT by wallet/ref or 409 `Original debit transaction not found`; compare amount or 409 `Refund amount must match original debit amount`; reject existing REFUND with 409 `Refund already processed for this reference`; add original debit amount to current balance; save new REFUND ledger with before/after, same ref, new key; map response. Full refund only, no partial refund, no second debit for same reference. Do not restore historical balance because intervening operations may have occurred.

Proposed test ref `88888888-8888-8888-8888-888888888888`, debit key `refund-experiment-debit-001`, refund key `refund-experiment-refund-001`, 5000→4200→5000, exact replay no second credit; wrong amount/new key/nonexistent ref/other wallet 409. Specific results not confirmed.

### 7.10 — history deferred

User skipped proposed `GET /api/wallets/{userId}/transactions?page=0&size=10`. Wallet core documentation requested and reportedly delivered separately; no verified artifact path in this handover. No real payment gateway, failed attempt ledger, global reference uniqueness, advanced concurrency or production auth verified.

## 6. Phase 8 — Eureka and multi-instance deployment

`discovery-server`, package `com.micro.discovery_server`, Eureka Server + Actuator, `@EnableEurekaServer`, compatible Spring Cloud BOM.

```properties
spring.application.name=discovery-server
server.port=8761
eureka.client.register-with-eureka=false
eureka.client.fetch-registry=false
management.endpoints.web.exposure.include=health,info
```

Booking/Wallet add `spring-cloud-starter-netflix-eureka-client`; no explicit @EnableDiscoveryClient needed.

```properties
eureka.client.service-url.defaultZone=http://localhost:8761/eureka/
eureka.client.register-with-eureka=true
eureka.client.fetch-registry=true
eureka.instance.prefer-ip-address=true
eureka.instance.instance-id=${spring.application.name}:${server.port}
```

Run second instance in service directory `./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8084"` (8082 for Booking). Dashboard `http://localhost:8761`, registry `/eureka/apps`, `/eureka/apps/WALLET-SERVICE`, optional Accept application/json. **Confirmed:** both services UP(2). UP is not proof of DB health. Local instance ID scheme assumes unique ports on one host.

8.7/8.8 discussed heartbeats (30s), lease (90s nominal), registry fetch (30s), eviction (60s), caches and self-preservation (85% default threshold). Force-kill can leave stale instances; tiny dev registry may retain them indefinitely; not guaranteed removal at 90s. Graceful deregistration different. Specific force-kill tests not confirmed.

## 7. Phase 9 — Feign, load balancing and resilience

### 9.1–9.6 — confirmed working

Booking dependencies `spring-cloud-starter-openfeign`, `spring-cloud-starter-loadbalancer`, compatible BOM. Main class `@EnableFeignClients`, retain `@EnableScheduling`. Wallet need not depend on Feign.

```java
@FeignClient(name="wallet-service")
public interface WalletClient {
 @GetMapping("/api/wallets/{userId}")
 WalletResponse getWallet(@PathVariable("userId") UUID userId);
}
```

`com.micro.booking_service.client.WalletClient`; local `dto.WalletResponse` matches Wallet JSON. Temporary `WalletIntegrationTestController` at `/api/test/wallet`, GET `/{userId}` initially injects WalletClient, later WalletIntegrationService. WalletController logs `@Value("${server.port}")` with SLF4J. GET `http://localhost:8081/api/test/wallet/11111111-1111-1111-1111-111111111111` confirmed. Ten sequential calls distributed 5–5 between 8083 and 8084, user confirmed.

Explanation: Eureka registry provides addresses, does not forward HTTP. Feign proxy uses `FeignBlockingLoadBalancerClient`, `LoadBalancerClientFactory`, `ServiceInstanceListSupplier`, `RoundRobinLoadBalancer`; local counter/random starting position. Hardcoded Feign URL bypasses discovery load balancing (not tested). Round robin per client JVM, not global. Graceful shutdown Wallet8084 confirmed all calls routed to8083 (9.7). Abrupt kill, all down, stale cache, recovery tests proposed not confirmed. `lsof -nP -iTCP:8084 -sTCP:LISTEN`, `kill -9 PID` discussed. All down can produce synthetic 503 then Feign exception.

### Slow service and timeouts — deferred

Proposed Wallet GET sleep15000, Booking `server.tomcat.threads.max=10`, `.min-spare=2`, Feign connectTimeout3000/readTimeout30000 then readTimeout2000, ten concurrent calls and independent `/ping`. User explicitly chose to go directly to circuit breaker; explicit Feign timeout tuning only if necessary. Not confirmed performed. Circuit breaker does not replace timeout.

### 9.10 — Circuit breaker reported completed

Dependencies `spring-cloud-starter-circuitbreaker-resilience4j`, `spring-boot-starter-aspectj`; original `spring-boot-starter-aop` missing dependency version, corrected assuming Boot4; verify actual POM. Wrapper for read-only GET:

```java
@Service
public class WalletIntegrationService {
 private static final Logger log=LoggerFactory.getLogger(WalletIntegrationService.class);
 private final WalletClient walletClient;
 public WalletIntegrationService(WalletClient walletClient){this.walletClient=walletClient;}
 @CircuitBreaker(name="walletService",fallbackMethod="walletFallback")
 public WalletResponse getWallet(UUID userId){
  log.info("Attempting Wallet Service call");
  return walletClient.getWallet(userId);
 }
 public WalletResponse walletFallback(UUID userId,Throwable exception){
  log.warn("Wallet fallback triggered: {}",exception.getClass().getSimpleName());
  if(exception instanceof FeignException.NotFound)
   throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Wallet not found");
  throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Wallet Service is temporarily unavailable");
 }
}
```

Annotation `io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker`. Test controller injects wrapper.

```properties
resilience4j.circuitbreaker.instances.walletService.sliding-window-type=COUNT_BASED
resilience4j.circuitbreaker.instances.walletService.sliding-window-size=5
resilience4j.circuitbreaker.instances.walletService.minimum-number-of-calls=5
resilience4j.circuitbreaker.instances.walletService.failure-rate-threshold=60
resilience4j.circuitbreaker.instances.walletService.wait-duration-in-open-state=30s
resilience4j.circuitbreaker.instances.walletService.permitted-number-of-calls-in-half-open-state=2
resilience4j.circuitbreaker.instances.walletService.automatic-transition-from-open-to-half-open-enabled=true
resilience4j.circuitbreaker.instances.walletService.ignore-exceptions[0]=feign.FeignException$NotFound
resilience4j.circuitbreaker.instances.walletService.event-consumer-buffer-size=50
management.endpoints.web.exposure.include=health,info,circuitbreakers,circuitbreakerevents,metrics
```

CLOSED → OPEN after 3 failures in window of 5; minimum 5 calls; OPEN rejects without remote call; HALF_OPEN after 30s, two trial calls, both fail reopen, both succeed close, one each 50% closes assuming no slow-call threshold. Defaults discussed slowCallRateThreshold100%, slowCallDurationThreshold60s (verify version). Per JVM, not concurrency limiter. Actuator `/actuator/circuitbreakers`, `/actuator/circuitbreakerevents`, `/actuator/metrics`. User reported completed, exact transition test results unavailable. Financial wrapper does not yet have dedicated CB.

### 9.11 — Bulkhead explicitly deferred

Proposed semaphore maxConcurrentCalls4, maxWaitDuration0, ignore BulkheadFullException in CB; ten concurrent requests with five-second delay expected four accepted, six rejected. Not implemented. **User explicitly requested reminder at end of project to implement/test Bulkhead.**

### 9.12 — controlled retry proposed, unverified/deferred

Separate `WalletRetryService.getWallet` annotated `@Retry(name="walletRetry")`, outer CB wrapper invokes it, fallback outside retry. GET only. User moved to integration without confirming implementation.

```properties
resilience4j.retry.instances.walletRetry.max-attempts=3
resilience4j.retry.instances.walletRetry.wait-duration=500ms
resilience4j.retry.instances.walletRetry.enable-exponential-backoff=true
resilience4j.retry.instances.walletRetry.exponential-backoff-multiplier=2
resilience4j.retry.instances.walletRetry.retry-exceptions[0]=feign.RetryableException
resilience4j.retry.instances.walletRetry.retry-exceptions[1]=feign.FeignException$ServiceUnavailable
resilience4j.retry.instances.walletRetry.retry-exceptions[2]=feign.FeignException$BadGateway
resilience4j.retry.instances.walletRetry.retry-exceptions[3]=feign.FeignException$GatewayTimeout
```

CB records logical outcome, OPEN blocks all attempts. Default Spring Cloud Feign Retryer.NEVER_RETRY unless overridden; LB retry separate. Avoid retry amplification. Proposed tests normal one attempt, down three, open zero; not confirmed.

## 8. Phase 10.4 — Booking–Wallet financial integration

### 10.4.1 — pricing (all tests user-confirmed)

Proposed migration name `V4__add_ticket_pricing.sql` (verify next version): add `seat_inventory.price NUMERIC(19,2)` and `bookings.amount NUMERIC(19,2)`, backfill dev seat 800 and booking from seat, NOT NULL and positive checks. Entities BigDecimal precision19 scale2. Hold sets `booking.setAmount(seat.getPrice())` after locking. Add amount to both response records and all constructor call sites. Test: hold at 800, update inventory price to1200, same key returns original800, expire then fresh key1200. User confirmed all tests passed. New inventory inserts require price. Price is server-derived, never trusted from confirm request.

### 10.4.2/10.4.3 — financial Feign methods (provisionally working)

Booking-local DTOs (Wallet's response enum represented as String):
```java
public record WalletTransactionRequest(UUID userId,BigDecimal amount,UUID referenceId,String idempotencyKey) {}
public record WalletTransactionResponse(UUID transactionId,UUID walletId,UUID userId,String transactionType,BigDecimal amount,BigDecimal balanceBefore,BigDecimal balanceAfter,UUID referenceId,Instant createdAt) {}
```

Extend `WalletClient`:
```java
@PostMapping("/api/wallets/debit")
WalletTransactionResponse debitWallet(@RequestBody WalletTransactionRequest request);
@PostMapping("/api/wallets/refund")
WalletTransactionResponse refundWallet(@RequestBody WalletTransactionRequest request);
```

`WalletPaymentService` separate from GET `WalletIntegrationService`, inject WalletClient. `debitWallet(UUID bookingId,UUID userId,BigDecimal amount)` builds `(userId,amount,bookingId,"debit-"+bookingId)` and invokes debit; refund analogous `"refund-"+bookingId`. No @Transactional, CB or retry on financial wrapper in proposed code. Temporary `WalletIntegrationTestController` adds POST `/api/test/wallet/debit` and `/api/test/wallet/refund`, forwards reference/user/amount, ignores caller key. Remove/restrict dev endpoints before exposure.

Proposed tests User A, ref `aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa`, amount800, 5000→4200, repeat same transaction ID/balance, cross Booking8082 replay, refund→5000, repeat refund no second credit, two ledger rows. Refund Feign 404 observed; suggested direct Wallet8083/8084 POST, check mapping and stale instance, distinguish route404 from wallet not found and missing original debit409. User said integration seems okay for now; root cause not verified, individual tests not all confirmed.

```properties
logging.level.com.micro.booking_service.client.WalletClient=DEBUG
spring.cloud.openfeign.client.config.wallet-service.loggerLevel=FULL
```
Full logging dev only.

### 10.4.4 — PAYMENT_PENDING and scheduler protection

Proposed and relied on by next phase; independent migration/scheduler test not confirmed. Add PAYMENT_PENDING to BookingStatus, leave SeatStatus unchanged. Seat remains HELD with same holder and original expiry during payment. Migration proposed `V5__add_payment_pending_status.sql`:
```sql
ALTER TABLE bookings DROP CONSTRAINT IF EXISTS chk_booking_status;
ALTER TABLE bookings ADD CONSTRAINT chk_booking_status CHECK(status IN ('HELD','PAYMENT_PENDING','CONFIRMED','EXPIRED','CANCELLED','PAYMENT_FAILED'));
DROP INDEX IF EXISTS uk_active_booking_seat;
CREATE UNIQUE INDEX uk_active_booking_seat ON bookings(seat_id) WHERE status IN ('HELD','PAYMENT_PENDING','CONFIRMED');
```
Verify actual check constraint name:
```sql
SELECT conname,pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid='bookings'::regclass;
```

Candidate query:
```java
@Query(value="""
SELECT s.id FROM seat_inventory s
WHERE s.status='HELD' AND s.hold_expires_at<=CURRENT_TIMESTAMP
AND EXISTS (SELECT 1 FROM bookings b WHERE b.seat_id=s.id AND b.status='HELD')
ORDER BY s.hold_expires_at,s.id LIMIT :batchSize
""",nativeQuery=true)
List<UUID> findExpiredSeatIds(@Param("batchSize") int batchSize);
@Query(value="""
SELECT * FROM seat_inventory WHERE id=:seatId AND status='HELD'
AND hold_expires_at<=CURRENT_TIMESTAMP FOR UPDATE SKIP LOCKED
""",nativeQuery=true)
Optional<SeatInventory> findExpiredSeatForUpdate(@Param("seatId") UUID seatId);
```

Inside `BookingExpiryTransactionService.expireSeat`, after seat lock, before HELD booking lookup:
```java
if(bookingRepository.existsBySeat_IdAndStatus(seat.getId(),BookingStatus.PAYMENT_PENDING)) return false;
```
First filter prevents pending rows starving candidate batches; second protects race between selection and locking. User explicitly asked why HELD seat not expired after prepare: booking status is now PAYMENT_PENDING, both protections exclude it. Two-minute deadline is for initiating payment, not finishing it. Example hold10:00, prepare10:01:58, expiry10:02, scheduler skips10:02:01, debit completes10:02:05, final SOLD/CONFIRMED. Pending can remain indefinitely until reconciliation. Proposed dev test manual pending state under seat lock, wait beyond expiry, other user gets409, reset only if known no debit; not confirmed performed.

```java
public record PaymentContext(UUID bookingId,UUID seatId,UUID userId,BigDecimal amount) {}
```

### 10.4.5 — payment orchestration (code supplied; user reached testing, exact repository parity unverified)

No Booking DB transaction held during Feign. Three independent transactions: Booking prepare, Wallet debit+ledger, Booking complete/fail. Distributed operation not atomic. Separate bean boundaries ensure proxy commit before network call. No automatic financial retry at this phase.

New `dto.PaymentPreparation`:
```java
public record PaymentPreparation(PaymentContext paymentContext,ConfirmBookingResponse existingResponse) {
 public boolean requiresPayment(){return paymentContext!=null;}
}
```
Exactly one component should be populated; nullable design does not enforce invariant. Java records automatically generate accessors `paymentContext()` and `existingResponse()`; user asked where latter came from. New payment returns `(context,null)`, existing/terminal returns `(null,mapToResponse(...))`. Orchestrator decides whether to dispatch based on requiresPayment. Existing response is current state, not necessarily success.

New `service.BookingConfirmationTransactionService` injects BookingRepository and SeatInventoryRepository (`seatRepository`). Discussed code (imports/package layout verify against repo):
```java
@Service
public class BookingConfirmationTransactionService {
 private final BookingRepository bookingRepository;
 private final SeatInventoryRepository seatRepository;
 public BookingConfirmationTransactionService(BookingRepository bookingRepository,SeatInventoryRepository seatRepository){
  this.bookingRepository=bookingRepository;this.seatRepository=seatRepository;
 }
 private SeatInventory lockSeat(UUID bookingId){
  UUID seatId=bookingRepository.findSeatIdByBookingId(bookingId)
   .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Booking not found"));
  return seatRepository.findByIdForUpdate(seatId)
   .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Seat not found"));
 }
 @Transactional
 public PaymentPreparation preparePayment(UUID bookingId,UUID userId){
  SeatInventory seat=lockSeat(bookingId);
  Booking booking=bookingRepository.findById(bookingId)
   .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Booking not found"));
  if(!booking.getUserId().equals(userId))
   throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Booking does not belong to this user");
  if(booking.getStatus()==BookingStatus.CONFIRMED || booking.getStatus()==BookingStatus.PAYMENT_PENDING
   || booking.getStatus()==BookingStatus.EXPIRED || booking.getStatus()==BookingStatus.PAYMENT_FAILED)
   return new PaymentPreparation(null,mapToResponse(booking,seat));
  if(booking.getStatus()!=BookingStatus.HELD)
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Booking cannot be confirmed");
  validateSeatOwnership(booking,seat);
  if(!seat.getHoldExpiresAt().isAfter(Instant.now())){
   booking.setStatus(BookingStatus.EXPIRED);releaseSeat(seat);
   return new PaymentPreparation(null,mapToResponse(booking,seat));
  }
  booking.setStatus(BookingStatus.PAYMENT_PENDING);
  return new PaymentPreparation(new PaymentContext(booking.getId(),seat.getId(),booking.getUserId(),booking.getAmount()),null);
 }
 @Transactional
 public ConfirmBookingResponse completePayment(UUID bookingId){
  SeatInventory seat=lockSeat(bookingId);
  Booking booking=bookingRepository.findById(bookingId).orElseThrow();
  if(booking.getStatus()==BookingStatus.CONFIRMED)return mapToResponse(booking,seat);
  if(booking.getStatus()!=BookingStatus.PAYMENT_PENDING)
   throw new IllegalStateException("Booking is not awaiting payment completion");
  validateSeatOwnership(booking,seat);
  seat.setStatus(SeatStatus.SOLD);seat.setHeldByUserId(null);seat.setHoldExpiresAt(null);
  booking.setStatus(BookingStatus.CONFIRMED);booking.setConfirmedAt(Instant.now());
  return mapToResponse(booking,seat);
 }
 @Transactional
 public ConfirmBookingResponse failPayment(UUID bookingId){
  SeatInventory seat=lockSeat(bookingId);
  Booking booking=bookingRepository.findById(bookingId).orElseThrow();
  if(booking.getStatus()==BookingStatus.PAYMENT_FAILED)return mapToResponse(booking,seat);
  if(booking.getStatus()!=BookingStatus.PAYMENT_PENDING)
   throw new IllegalStateException("Booking is not awaiting payment");
  validateSeatOwnership(booking,seat);
  booking.setStatus(BookingStatus.PAYMENT_FAILED);releaseSeat(seat);
  return mapToResponse(booking,seat);
 }
 private void validateSeatOwnership(Booking booking,SeatInventory seat){
  if(seat.getStatus()!=SeatStatus.HELD || !booking.getUserId().equals(seat.getHeldByUserId()) || seat.getHoldExpiresAt()==null)
   throw new IllegalStateException("Booking and seat inventory are inconsistent");
 }
 private void releaseSeat(SeatInventory seat){
  seat.setStatus(SeatStatus.AVAILABLE);seat.setHeldByUserId(null);seat.setHoldExpiresAt(null);
 }
 private ConfirmBookingResponse mapToResponse(Booking booking,SeatInventory seat){
  return new ConfirmBookingResponse(booking.getId(),seat.getId(),seat.getSeatNumber(),booking.getStatus().name(),booking.getConfirmedAt(),booking.getAmount());
 }
}
```

User asked why validateSeatOwnership: booking user vs request user validates authorization; booking status validates lifecycle; seat status/holder/expiry validate cross-table consistency. Example booking B001 user A HELD, seat S001 HELD by B: authorization passes but helper rejects, prevents wrong debit/sale/release. Lock prevents concurrent modification, not preexisting inconsistency; partial index prevents multiple active bookings, not mismatched holder. Revalidate across independent transactions because lock released during Feign. Duplicate identical checks within same locked transaction redundant; helper should replace inline duplicates, not repeat them before response. Never call HELD-only helper after setting SOLD/AVAILABLE. Response mapper only maps. Failure during completePayment rolls back Booking only; Wallet debit may already be committed. Expiry not rechecked in completePayment because payment initiated before deadline.

#### Structured rejection (proposed in 10.4.5)

Not all Wallet409s mean no debit: duplicate reference could mean already paid. Wallet `exception.InsufficientBalanceException extends RuntimeException`, message `Insufficient wallet balance`; replace insufficient branch after idempotency/ref checks. `dto.WalletErrorResponse(String code,String message)`; `exception.WalletExceptionHandler @RestControllerAdvice`, `@ExceptionHandler(InsufficientBalanceException.class)` returns 409 with `{"code":"INSUFFICIENT_BALANCE","message":"Insufficient wallet balance"}`. Merge into existing advice if present. Restart both instances. Missing wallet/route404 and other409 treated unknown, not definitive failure. Exact implementation unverified.

Booking local same WalletErrorResponse record; Jackson3 `tools.jackson.databind.json.JsonMapper` proposed for inferred Boot4, verify actual dependency. `BookingService` injects confirmationTransactionService and walletPaymentService, retains hold dependencies. Remove method/class ambient @Transactional around confirmation. Code supplied:
```java
private final JsonMapper jsonMapper=new JsonMapper();
private boolean isInsufficientBalance(FeignException exception){
 if(exception.status()!=409)return false;
 try{
  WalletErrorResponse error=jsonMapper.readValue(exception.contentUTF8(),WalletErrorResponse.class);
  return error!=null && "INSUFFICIENT_BALANCE".equals(error.code());
 }catch(Exception parsingException){return false;}
}
public ConfirmBookingResponse confirmBooking(UUID bookingId,ConfirmBookingRequest request){
 PaymentPreparation preparation=confirmationTransactionService.preparePayment(bookingId,request.userId());
 if(!preparation.requiresPayment())return preparation.existingResponse();
 PaymentContext context=preparation.paymentContext();
 WalletTransactionResponse payment;
 try{
  payment=walletPaymentService.debitWallet(context.bookingId(),context.userId(),context.amount());
 }catch(FeignException exception){
  if(isInsufficientBalance(exception))return confirmationTransactionService.failPayment(context.bookingId());
  throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Payment outcome uncertain. Booking remains pending.",exception);
 }
 validatePaymentResponse(context,payment);
 return confirmationTransactionService.completePayment(context.bookingId());
}
private void validatePaymentResponse(PaymentContext context,WalletTransactionResponse payment){
 if(payment==null || payment.transactionId()==null || !context.bookingId().equals(payment.referenceId())
  || !context.userId().equals(payment.userId()) || !"DEBIT".equals(payment.transactionType())
  || payment.amount()==null || context.amount().compareTo(payment.amount())!=0)
  throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Payment response could not be verified");
}
```
Do not catch local finalization failure as definitive Wallet rejection. Response validation checks transaction ID, ref, user, type and amount. Unknown outcome leaves pending. Proposed `spring.cloud.loadbalancer.retry.enabled=false`, no @Retry on payment wrapper, retain default Feign no retry. Assumes one dispatch for definitive rejection; failed Wallet attempts not durable, retry could later succeed. No blind refund or release on uncertainty.

Controller proposed:
```java
@PostMapping("/{bookingId}/confirm")
public ResponseEntity<ConfirmBookingResponse> confirmBooking(@PathVariable UUID bookingId,@Valid @RequestBody ConfirmBookingRequest request){
 ConfirmBookingResponse response=bookingService.confirmBooking(bookingId,request);
 if("PAYMENT_PENDING".equals(response.status()))return ResponseEntity.accepted().body(response);
 return ResponseEntity.ok(response);
}
```
PAYMENT_FAILED and EXPIRED return 200 business outcome in this contract. User does not supply amount/ref/payment key.

### 10.4.6 — testing and actual blocker

Proposed test 1: fresh hold `POST http://localhost:8081/api/bookings/hold` with seat2222…, user1111…, key `payment-integration-001`; confirm `POST /api/bookings/{bookingId}/confirm` body `{"userId":"11111111-1111-1111-1111-111111111111"}`. Expected CONFIRMED, SOLD, amount800, balance5000→4200, one debit. Adjust for actual seat price if 1200. Test 2 repeat on8082 expected same CONFIRMED, no new debit or Feign call. Test 3 user balance500, seat800 expected PAYMENT_FAILED, AVAILABLE, holder/expiry null, balance500, no debit, other user can hold. Test 4 concurrent same booking confirm to8081/8082 expected one dispatch, 200 CONFIRMED + 202 PAYMENT_PENDING or two 200 CONFIRMED depending timing. These are expected, NOT passed results.

```bash
BOOKING_ID="your-booking-uuid"
for PORT in 8081 8082; do
 (curl -s -X POST "http://localhost:$PORT/api/bookings/$BOOKING_ID/confirm" \
 -H 'Content-Type: application/json' \
 -d '{"userId":"11111111-1111-1111-1111-111111111111"}'; echo) &
done
wait
```

Illustrative states:
| Stage | Booking | Seat | Wallet balance | Debit ledger |
|---|---|---|---:|---|
| Hold | HELD | HELD | 5000 | none |
| Prepare committed | PAYMENT_PENDING | HELD | 5000 | none |
| Debit committed | PAYMENT_PENDING | HELD | 4200 | one |
| Finalized | CONFIRMED | SOLD | 4200 | one |
| Definite insufficient (different example starting500) | PAYMENT_FAILED | AVAILABLE | 500 | none |
| Response lost after debit | PAYMENT_PENDING | HELD | 4200 | one |

**Actual report:** first confirm produced Service Unavailable, second appeared to work because preparation has existing booking. No actual status or ledger supplied. Hypothesis: prepare committed, Feign failed or validation failed, second returned pending without retry. Alternative: booking really confirmed; inspect evidence. Explicit 503 sources in supplied code: catch FeignException except structured insufficient; validatePaymentResponse mismatch. Possible underlying discovery/stale instance/endpoint/timeout/Wallet internal error, not established. Need first response and stack trace, second complete JSON and HTTP status, both DB outputs. Enable Feign FULL logging as above in dev. Do not reset/release or blindly retry debit.

Booking DB diagnostic:
```sql
SELECT b.id,b.user_id,b.status AS booking_status,b.amount,b.confirmed_at,
 s.seat_number,s.status AS seat_status,s.held_by_user_id,s.hold_expires_at
FROM bookings b JOIN seat_inventory s ON b.seat_id=s.id
WHERE b.id='<your-booking-id>';
```
Wallet DB diagnostic:
```sql
SELECT id,transaction_type,amount,balance_before,balance_after,reference_id,idempotency_key
FROM wallet_transactions WHERE reference_id='<your-booking-id>';
```
Expected success invariant: CONFIRMED/SOLD, exactly one debit, amount=booking.amount, ref=booking.id, key `debit-{bookingId}`. Pending/HELD no ledger means no recorded debit yet, not proof no in-flight operation. Pending/HELD with debit means payment committed but finalization incomplete. CONFIRMED/SOLD with matching debit means successful state. Other combinations require investigation. Development halted before evidence supplied.

## 9. Deferred work and future roadmap (not authorization to implement)

- Diagnose current 503, verify actual code/migrations and all 10.4.6 tests when user resumes.
- Distributed failure simulation (10.4.7 discussed): crash before dispatch, response lost after commit, crash after debit, Wallet unavailable, Booking finalize failure. Pending retained, no automatic recovery yet.
- Phase 11 Saga orchestration/reconciliation and compensating refund. Durable attempt ownership, payment transaction ID/payment_started_at persistence discussed as possible future work, not implemented or finalized. Absence of ledger not sufficient to conclude no in-flight debit. No blind compensation.
- Kafka BookingConfirmed event only after SOLD/CONFIRMED; transactional outbox and idempotent consumers planned. Notification service to log confirmations. Event/User services, Gateway, JWT/Keycloak, Redis cache/rate limiter pending. No exact final phase numbering confirmed.
- Explicit Feign timeout tuning deferred; controlled GET retry unverified; dedicated payment circuit breaker pending. Bulkhead deferred with explicit reminder at project end.
- Optimistic locking skipped, advanced deadlock/timeout tests, concurrent wallet tests, expiry races and batch failure tests deferred. Global exception handling/hardening not complete. Wallet history skipped. Temporary test APIs removal, auth, secure top-up, production configuration and load testing pending.

## 10. Documentation expectations and evidence limitations

User requested final comprehensive Word document at project completion, chronological and sectionwise, every question/minor detail, errors, failed approaches, reasoning, solutions, code, database states, diagrams/flows, experiments and test outcomes. Per-service Booking/Wallet documents reportedly delivered previously, but not verified here. This Markdown is a separate Codex handover requested now, not the final project document. Keep future discussion history and distinguish observed from expected.

This handover synthesizes accessible Project Design conversations, retained conversation summaries and retrieved prior context. It is not a verbatim transcript; some earlier messages were truncated, exact early phase numbering and final repository contents unavailable. Earlier HLD/specification had a different proposed order (Auth/User/Event first, then unsafe booking and locks) and ports; actual reported implementation started with Booking and Wallet. Do not substitute that initial roadmap for current implementation. Code blocks reproduce discussed contracts/logic, sometimes compacted for handover; not independently compiled or executed. No new architectural decisions made for this handover. Codex should use repository as authority for actual code and this document for historical intent, user decisions and outstanding evidence. Preserve development halt until user explicitly resumes.
