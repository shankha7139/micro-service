# SeatRush — Codex context handover

**Prepared:** 23 December 2026  
**Purpose:** Transfer the SeatRush design and development conversation to OpenAI Codex, which already has access to the actual repository.  
**Scope:** The initial SeatRush project-design conversation, its original specification and revised HLD/LLD blueprint, and a separately marked summary of later SeatRush follow-up context where available. This is a historical handover, not a request to implement, redesign or roll back the repository.

## 0. How Codex should interpret this document

- **CONFIRMED:** An explicit user statement or directly visible evidence confirms the action or result.
- **PROPOSED:** A design, code snippet, instruction, expected result or test plan was discussed, but its execution was not confirmed in the initial conversation.
- **DECIDED / DEFERRED:** The user explicitly chose a direction or postponed an item; this does not prove its implementation.
- **LATER SUMMARY:** Information available from summaries/excerpts of subsequent SeatRush conversations, not the full source code or complete test logs. Do not treat as a fully verified repository inventory.
- **UNKNOWN:** No evidence is available for the exact implementation or outcome.

The current repository, migrations and test results take precedence over historical proposed snippets. Do not recreate classes solely because they appear in the old design. Do not assume the initial chat's implementation checkpoint is still the current state. In particular, later package names, field names, endpoints and phase numbers may differ. No repository files were inspected when creating this handover. No new architecture or code changes were requested or performed.

The user wants to build SeatRush personally and learn the engineering concepts step by step. The established teaching approach is to explain a problem, design a solution, implement it in small increments, reproduce or test the behavior, inspect the database and explain why the result occurs. Avoid simply dumping a full application. Keep the final comprehensive Word-document goal in mind (see Appendix C).

## 1. Project origin, user skill level and objective

SeatRush is a **flash-sale concert ticket booking platform**. Thousands of users compete for a few hundred seats as soon as sales open, paying from an in-app wallet. Software bugs should be observable as double-booked seats or inconsistent money balances, making the project a practical distributed-systems and concurrency exercise.

### User's stated starting knowledge

Already has a decent idea of:

- Microservices
- Service discovery
- PostgreSQL
- Docker Compose
- API Gateway
- Apache Kafka producers and consumers
- Circuit breakers
- Spring Security
- Keycloak (spelled `Keyclick` in the initial message)

Specifically wants to learn:

- JWT authentication
- Rate limiting
- Java `ReentrantLock`
- Database locking
- Pessimistic locking

Optimistic locking was also included in the requested experiments. The user explicitly wants to observe a bug before applying a solution and later run multiple instances to reproduce production-style contention.

### Target acceptance criteria (user's own brief; NOT test results)

1. 10,000 requests for 100 seats sell exactly 100, under a test with sufficient valid customers/funds and successful confirmations.
2. No wallet goes negative; total debits match sold seats (with explicit compensation accounted for in the design).
3. Killing Wallet mid-sale leaves no seat permanently stuck in `HELD`.
4. Correctness holds with two Booking Service instances.

The blueprint also specified duplicate HTTP requests/messages must not double-debit or double-confirm. No 10,000-request acceptance test was reported in the initial conversation.

## 2. Design sources and evolution

### 2.1 Initial specification (historical, 10 December 2026)

Source: `SeatRush project specification.pdf` (10 pages). The PDF specified three initial services: `auth-service` (8083, DB `auth`), `booking-service` (8081, DB `booking`), `wallet-service` (8082, DB `wallet`). Booking initially owned events, seats and bookings; Wallet was a later stage. The original domain used tables `event`, `seat`, `booking`, with `BIGINT` IDs, `Seat.bookedBy`, `Seat.version`, and `Booking.expiresAt`. The initial rule was that `AVAILABLE` seats have no owner and `HELD`/`SOLD` seats retain an owner. The original PDF also described confirming without a charge until Wallet is connected.

The original repository blueprint included `../../docker-compose.yml`, `../../docker/init.sql`, `scripts/hit.sh`, the services and tests `ConcurrentHoldTest.java`, `BookingLifecycleTest.java`, `SecurityRulesTest.java`. Exact original stage numbers and APIs are retained in Appendix A. The original API/schema names are not necessarily the names in the current repository.

### 2.2 User's revised project requirements (authoritative product intent)

The user asked for a richer service architecture and gave a more specific learning plan, including an initially hand-built Auth service and later Keycloak replacement. The requested services were API Gateway, Auth, Event, Booking, Wallet, Notification, and an added User service for login/profile context and seat belonging. Infrastructure: Eureka, PostgreSQL, Kafka, Redis, Docker Compose.

Main flow as provided by the user:

```text
hold seat (2 minutes) -> confirm -> debit wallet -> seat SOLD
    -> publish BookingConfirmed -> Notification logs confirmation

payment failure or hold expiry -> release seat
```

### 2.3 Revised HLD/LLD deliverable

Source: `SeatRush_Full_HLD_LLD_Design.docx` (28 pages, saved 10 December 2026). Title: **SeatRush — Flash-Sale Ticket Booking Platform, Complete High-Level Design (HLD) and Low-Level Design (LLD)**. It is a design baseline, not proof that its classes, endpoints or infrastructure exist. The initial assistant suggestion to use Keycloak immediately was superseded by the user's explicit request to issue RS256 JWTs manually first, then swap to Keycloak. An earlier assistant draft also mentioned a separate Payment Service, but the user's revised service list did not contain a confirmed separate deployable Payment Service; the final HLD uses Booking-to-Wallet orchestration and sometimes describes a conceptual payment component. Do not create a new Payment Service on that basis.

## 3. HLD — services, ownership and communication

All of the following are **target design**, unless a later implementation checkpoint specifically confirms an item.

| Component | Responsibility | Owns / boundary | Learning goal |
|---|---|---|---|
| API Gateway | Routing, edge JWT checks, throttling, correlation IDs | Routes and Redis-backed rate limits; no booking transactions | Gateway, JWT, rate limiter |
| Auth | Login/register, RS256 access tokens, refresh token rotation, logout, JWKS | Credentials, refresh-token records, signing-key metadata | JWT, Spring Security, OIDC migration |
| User | User profile and stable identity reference | User profiles, not live seat ownership or token issuance | Identity and service boundaries |
| Event | Concerts, static seating layouts, sale windows, CRUD | Event and seat-map templates, not operational availability | CRUD |
| Booking | Hold, confirm, cancel, expire, inventory, booking history | Operational seats and booking records | All concurrency/locking |
| Wallet | Balance, debit, refund/credit, ledger, transfers | Wallet rows and immutable ledger; no direct writes to Booking DB | Pessimistic locks, deadlocks, idempotency |
| Notification | Consume `BookingConfirmed` and log confirmations initially | Delivery/log state if added | Kafka consumer |
| Eureka | Register/discover services and instances | Service registry; separate client/load-balancer chooses instance | Discovery and load balancing |
| PostgreSQL | Durable transactions and invariants | Separate logical DBs per service, may share one PostgreSQL server locally | Transactions and row locks |
| Kafka | Asynchronous domain events and notification propagation | Topics and consumer offsets | Producer/consumer, retries, outbox |
| Redis | Shared rate-limiter counters; optional cache/short-lived coordination | Not the authoritative seat or wallet database | Distributed rate limiting |
| Docker Compose | Local reproducible infrastructure | Network, persistent volumes, health checks | Infrastructure and multi-instance testing |

### Logical flow

```mermaid
flowchart TD
    C[Client / Postman / load generator] --> G[API Gateway]
    G --> A[Auth service]
    G --> U[User service]
    G --> E[Event service]
    G --> B[Booking service]
    G --> W[Wallet service]
    G -. discovery .-> D[Eureka]
    G --> R[Redis rate limiter]
    A --> ADB[(Auth DB)]
    U --> UDB[(User DB)]
    E --> EDB[(Event DB)]
    E -. provision inventory .-> B
    B --> BDB[(Booking DB)]
    B -->|idempotent debit / credit| W
    W --> WDB[(Wallet DB)]
    B -->|outbox publisher| K[Kafka]
    K --> N[Notification service]
```

This is a representation of the agreed target design, not a diagram of services proven running. Keycloak was planned as an eventual replacement for hand-built Auth. A separate database per microservice means isolation of schema ownership; not one PostgreSQL server per service. Cross-service references such as `event_id` or `user_id` are scalar identifiers, not foreign keys or shared JPA entities. Event Service may provision Booking's inventory via an internal API or an event; it must not write the Booking DB directly.

Use synchronous HTTP where the caller needs an immediate result (e.g. hold), local DB transactions for atomic seat and booking changes, and Kafka for committed events/downstream asynchronous work. Eureka discovers instances while a load-balancing client or gateway selects a target. Kafka does not replace the immediate seat-hold result.

### Ownership design clarification

The user asked to add User Service for login and seat belonging. The assistant clarified that Auth owns credentials and token lifecycle, User owns profiles, and Booking owns seat ownership; this avoids moving seat state into User Service. JWT `sub` is the stable identity used for external user IDs. In the final design, services must derive the authenticated caller from a verified token, not a caller-controlled `userId` body field. Before JWT is implemented, the initial concurrency tests use supplied test IDs; the repository's exact temporary authentication mechanism must be inspected.

### Actors and rules (design)

- Visitor: register/login, browse public events/seats.
- USER: hold seats, confirm/cancel own hold, view own bookings and wallet.
- ADMIN: create events/seats, inspect owners, administer selected operations/top up test wallets.
- Internal service identity: protected service-to-service APIs, not open to ordinary callers.
- One active booking per seat; a hold lasts two minutes; a sale requires a successful wallet debit in the final integrated flow.
- Return 404 for a resource belonging to another user rather than revealing its existence; 401 missing/invalid JWT; 403 role denial; 409 business conflict; 429 throttled; 503 dependency unavailable.
- Customer cancellation/refund of a sold ticket initially out of scope; compensating wallet credit for failed finalization is a separate reliability requirement.

## 4. Build phases — preserve the different number schemes

### 4.1 User's explicit seven-phase learning sequence

| Phase | Work | Expected experiment / exit criterion | Initial-thread status |
|---|---|---|---|
| 1. Break it first | Booking without explicit locks or optimistic version protection; 500 requests at the same seat via `ExecutorService` and `CountDownLatch` | Reproduce double booking; retain test for subsequent phases | Planned; removal of `@Version` decided |
| 2. ReentrantLock | One lock per seat in `ConcurrentHashMap`; `lock()`, `tryLock(timeout)`, `lockInterruptibly()`, fairness | Protect one JVM, then demonstrate failure with two instances | Planned |
| 3. Database locks | `@Lock(LockModeType.PESSIMISTIC_WRITE)` / `SELECT ... FOR UPDATE`; `@Version` with retries; `FOR UPDATE SKIP LOCKED`; `NOWAIT`; `lock_timeout` | Compare throughput and behavior; shared DB protects two instances | Planned |
| 4. Deadlocks | Wallet-to-wallet gifting: A→B and B→A; source-first lock order then lower wallet ID first | Observe PostgreSQL deadlock abort then remove circular wait | Planned |
| 5. JWT by hand | RS256 access JWT, rotating refresh tokens, JWKS, validation at gateway and every service; later Keycloak | Expired, tampered, wrong-audience tokens rejected | Planned |
| 6. Rate limiter | Java token bucket guarded by `ReentrantLock`; Redis Lua or Gateway `RequestRateLimiter` | Login by IP, booking by JWT `sub`, HTTP 429 | Planned |
| 7. Reliability | Booking→Wallet circuit breaker, debit idempotency key, outbox, idempotent Kafka consumers | Safe retries and failures, consistent seats/money | Planned |

### 4.2 HLD/LLD roadmap (0–14, document numbering)

The HLD document had a different, more granular roadmap. Preserve it for reference; it was not executed serially in this initial conversation.

| Phase | Build | Exit criteria in blueprint |
|---|---|---|
| 0 | Repo, Compose PostgreSQL, Flyway, health checks | DBs start and migrations apply |
| 1 | Auth Service RS256/JWKS/refresh rotation | Login/register/refresh/logout and token tests |
| 2 | User Service profile linked by auth subject | `/users/me` works; no seat ownership in User |
| 3 | Event Service and seat templates | Event creation and inventory provisioning |
| 4 | Booking no-lock baseline and 500-thread test | Double booking reproduced; regression retained |
| 5 | `ReentrantLock` variants and two instances | One JVM protected and multi-JVM limitation demonstrated |
| 6 | Pessimistic, optimistic, `SKIP LOCKED`, `NOWAIT` | Two-instance correctness and comparison |
| 7 | Hold, confirm, cancel, expiry | Lifecycle tests pass |
| 8 | Wallet ledger, debit, transfer, deadlock demo | No negative balances, sorted lock order |
| 9 | Gateway, Eureka, JWT validation | Routing and service-level token validation |
| 10 | Local token bucket, then Redis | Shared throttling/429 |
| 11 | Kafka, outbox, Notification | Event eventually consumed once logically |
| 12 | Payment orchestration, circuit breaker, recovery | Outage/ambiguous outcomes reconciled |
| 13 | Load tests, metrics, documentation | 10k/100 acceptance tests and two instances |
| 14 | Optional Keycloak migration | Same domain logic with Keycloak tokens |

After the initial HLD, the assistant recommended **Booking first** rather than building Auth immediately: PostgreSQL, Booking schema/entities, basic API, unsafe booking, locking experiments, complete lifecycle, Wallet, distributed infrastructure and reliability. The user proceeded with this Booking-first sequence. This is a change in order, not evidence that phases 1–3 of the HLD had completed.

## 5. Chronological implementation — initial conversation

### 5.1 Infrastructure and project structure (CONFIRMED in part)

User reported creating PostgreSQL Docker configuration with database, username and password and showing their IntelliJ repository. The structure recognized in the screenshot was:

```text
Flash-Booking_MS/
├── .idea/
├── booking-service/
├── docker/
│   └── init.sql
├── .gitignore
└── docker-compose.yml
```

The user supplied this initial Compose configuration (formatting normalized; typo preserved):

```yaml
services:
  postgres:
    image: postgres:17
    environment:
      POSTGRES_USE: seatrush
      POSTGRES_PASSWORD: seatrush
      POSTGRES_DB: booking
    ports:
      - "5432:5432"
    volumes:
      - ./docker/init.sql:/docker-entrypoint-initdb.d/init.sql
```

`../../docker/init.sql` as provided:

```sql
CREATE DATABASE wallet;
```

**Error caught during review:** `POSTGRES_USE` was a typo; it should be `POSTGRES_USER`. A persistent named volume and explicit container name were suggested. Revised proposed Compose:

```yaml
services:
  postgres:
    image: postgres:17
    container_name: seatrush-postgres
    environment:
      POSTGRES_USER: seatrush
      POSTGRES_PASSWORD: seatrush
      POSTGRES_DB: booking
    ports:
      - "5432:5432"
    volumes:
      - ./docker/init.sql:/docker-entrypoint-initdb.d/init.sql
      - postgres_data:/var/lib/postgresql/data

volumes:
  postgres_data:
```

These credentials were supplied for local development, not a production secret-management pattern. The exact revised file contents were not subsequently pasted. `POSTGRES_DB: booking` creates the default DB. The init script creates `wallet`. Scripts under `/docker-entrypoint-initdb.d/` run on initial empty data-directory initialization, not on each startup. Do not automatically delete volumes to rerun an init script; a reset erases local data.

Verification commands discussed:

```bash
docker compose up -d
docker ps
docker exec -it seatrush-postgres psql -U seatrush -d booking
```

```sql
\l
\q
```

**Actual user confirmation:** “yes booking and wallet database exists”. Therefore the DB names `booking` and `wallet` are confirmed at that point. `auth`, `user`, `event` databases remained future scope in that initial checkpoint. This does not prove the exact container name or persistent volume was applied.

### 5.2 Steps 1–3 — Spring Boot Booking Service setup

Proposed Spring Initializr parameters:

| Setting | Value |
|---|---|
| Project | Maven |
| Language | Java |
| Packaging | Jar |
| Java | 21 |
| Group | `com.seatrush` |
| Artifact / Name | `booking-service` |
| Package | `com.seatrush.booking` |

Dependencies: Spring Web, Spring Data JPA, PostgreSQL Driver, Validation, Flyway Migration; Actuator recommended. Security, Eureka, Kafka, Redis and Resilience4j explicitly postponed until needed. Extract directly into `../../booking-service` rather than nesting another project of the same name; `pom.xml`, `mvnw`, `mvnw.cmd`, `src/main/java`, `src/main/resources`, `src/test`.

The UI checklist was marked complete and the user subsequently answered “yes” to having generated/imported the service into IntelliJ. This supports the setup milestone, not a verified Maven dependency list or successful application boot log. Exact Spring Boot, Spring Cloud and Java runtime versions are not established by this conversation.

### 5.3 Database configuration (PROPOSED; DB name correction confirmed)

`booking-service/src/main/resources/application.yml` was proposed. Earlier example URL used `booking_db`; corrected when actual DB name `booking` was supplied:

```yaml
spring:
  application:
    name: booking-service
  datasource:
    url: jdbc:postgresql://localhost:5432/booking
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
    driver-class-name: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: true
    open-in-view: false
  flyway:
    enabled: true
server:
  port: 8081
```

IntelliJ environment variables: `DB_USERNAME`, `DB_PASSWORD`, using locally configured DB credentials. Host-running service uses `localhost:5432`; a containerized service uses Compose DNS `postgres:5432`. The HLD Docker example used `booking_db` as an illustrative name; it must not replace the actual `booking` DB automatically.

Configuration reasoning:

- `spring.jpa.hibernate.ddl-auto=validate`: Hibernate validates mapped schema, not creates/updates it; Flyway owns schema migrations.
- `spring.jpa.open-in-view=false`: restrict persistence context to service/transaction layer instead of unintentionally lazy-loading during web response rendering.
- `spring.datasource.hikari.maximum-pool-size=10` (discussed in related setup context): maximum physical connections in the pool, not the number of concurrent HTTP requests or application threads.
- Flyway migration history stored in `flyway_schema_history`; applied migrations should not be silently modified. Use later migration or deliberately reset local data if appropriate.

### 5.4 Steps 4–6 — design Booking DB first

Initial architecture discussion loosely mentioned three tables (`events`, `seats`, `bookings`), but the actual implementation proposal was **two tables**: `seat_inventory` and `bookings`. Event metadata is external, represented by UUID `event_id`. Booking Service owns the live seat state and history. Unlike the PDF's `BIGINT` IDs and singular table names, this proposal uses UUID IDs and `seat_inventory` / `bookings`.

```mermaid
erDiagram
    SEAT_INVENTORY ||--o{ BOOKINGS : "seat_id"
    SEAT_INVENTORY {
        UUID id PK
        UUID event_id
        VARCHAR seat_number
        VARCHAR status
        UUID held_by_user_id
        TIMESTAMPTZ hold_expires_at
        BIGINT version
        TIMESTAMPTZ created_at
    }
    BOOKINGS {
        UUID id PK
        UUID seat_id FK
        UUID user_id
        VARCHAR status
        VARCHAR idempotency_key
        TIMESTAMPTZ created_at
        TIMESTAMPTZ confirmed_at
    }
```

The diagram shows the first proposed version column, subsequently explicitly removed by decision. No separate Event entity was coded in the later initial-thread snippets. The migration shown was:

**`src/main/resources/db/migration/V1__create_booking_schema.sql` — PROPOSED original snippet, before version removal**

```sql
CREATE TABLE seat_inventory (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    seat_number VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    held_by_user_id UUID,
    hold_expires_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_event_seat UNIQUE (event_id, seat_number),
    CONSTRAINT chk_seat_status
        CHECK (status IN ('AVAILABLE', 'HELD', 'SOLD'))
);

CREATE TABLE bookings (
    id UUID PRIMARY KEY,
    seat_id UUID NOT NULL,
    user_id UUID NOT NULL,
    status VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirmed_at TIMESTAMPTZ,
    CONSTRAINT fk_booking_seat FOREIGN KEY (seat_id)
        REFERENCES seat_inventory(id),
    CONSTRAINT chk_booking_status CHECK (status IN (
        'HELD', 'CONFIRMED', 'EXPIRED', 'CANCELLED', 'PAYMENT_FAILED'
    )),
    CONSTRAINT uk_user_idempotency UNIQUE (user_id, idempotency_key)
);

CREATE UNIQUE INDEX uk_active_booking_seat
ON bookings(seat_id)
WHERE status IN ('HELD', 'CONFIRMED');

CREATE INDEX idx_seat_event_status
ON seat_inventory(event_id, status);

CREATE INDEX idx_booking_user
ON bookings(user_id);

CREATE INDEX idx_booking_expiry
ON seat_inventory(hold_expires_at)
WHERE status = 'HELD';
```

Important: the proposed partial unique index constrains actual duplicate active booking inserts even without explicit row locking. That matters when trying to reproduce an unsafe race. The original PDF planned adding a partial unique index only after the locking experiments; this later V1 snippet included it up front. Do not infer which migration was applied to the actual DB. Inspect the repository and database. The proposed unique user/idempotency key scopes key reuse to a user; SQL NULL values can coexist, and actual later idempotency behavior needs verification. No separate held-until timestamp on each booking was included in this exact V1 snippet (the expiry lives on `seat_inventory`). Earlier designs used `booking.expires_at`; this is a historical difference, not a request to add a new field.

Verification commands proposed:

```sql
\c booking
\dt
\d seat_inventory
\d bookings
SELECT * FROM flyway_schema_history;
```

User's “yes” confirmed the Spring Boot project was imported; the initial chat did not contain actual output of `\dt`, Flyway, JPA validation or successful application startup. No confirmed table rows at this point.

## 6. Steps 7–9 — exact proposed JPA code and repository structure

The initial chat used the package `com.seatrush.booking`, even though later error excerpts show a different package (`com.micro.booking_service`). Do not rename current code just to match these early illustrative snippets.

```text
com.seatrush.booking/
├── BookingServiceApplication.java
├── config/
├── controller/
├── dto/
│   ├── request/
│   └── response/
├── entity/
│   ├── SeatInventory.java
│   ├── Booking.java
│   ├── SeatStatus.java
│   └── BookingStatus.java
├── repository/
│   ├── SeatInventoryRepository.java
│   └── BookingRepository.java
├── service/
├── exception/
├── locking/
└── messaging/
```

### 6.1 Enums (PROPOSED)

`SeatStatus.java`:

```java
package com.seatrush.booking.entity;

public enum SeatStatus {
    AVAILABLE,
    HELD,
    SOLD
}
```

`BookingStatus.java`:

```java
package com.seatrush.booking.entity;

public enum BookingStatus {
    HELD,
    CONFIRMED,
    EXPIRED,
    CANCELLED,
    PAYMENT_FAILED
}
```

Enums enforce a controlled vocabulary; `@Enumerated(EnumType.STRING)` stores names rather than ordinal numbers.

### 6.2 `SeatInventory.java` (PROPOSED before explicit version removal)

```java
package com.seatrush.booking.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "seat_inventory",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_event_seat",
            columnNames = {"event_id", "seat_number"}
        )
    }
)
public class SeatInventory {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "seat_number", nullable = false, length = 20)
    private String seatNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatStatus status = SeatStatus.AVAILABLE;

    @Column(name = "held_by_user_id")
    private UUID heldByUserId;

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    @Version
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SeatInventory() {
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public String getSeatNumber() { return seatNumber; }
    public SeatStatus getStatus() { return status; }
    public UUID getHeldByUserId() { return heldByUserId; }
    public Instant getHoldExpiresAt() { return holdExpiresAt; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public void setStatus(SeatStatus status) { this.status = status; }
    public void setHeldByUserId(UUID heldByUserId) {
        this.heldByUserId = heldByUserId;
    }
    public void setHoldExpiresAt(Instant holdExpiresAt) {
        this.holdExpiresAt = holdExpiresAt;
    }
}
```

After the user's decision, remove `@Version` and `version` from the experiment baseline; if removing the field, the getter `getVersion()` cannot remain referencing it. The original assistant's reply only mentioned removing the field and migration column. No actual version-drop migration file name was provided.

### 6.3 `Booking.java` (PROPOSED)

```java
package com.seatrush.booking.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "bookings")
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id", nullable = false)
    private SeatInventory seat;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BookingStatus status;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    protected Booking() {
    }

    public UUID getId() { return id; }
    public SeatInventory getSeat() { return seat; }
    public UUID getUserId() { return userId; }
    public BookingStatus getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public void setSeat(SeatInventory seat) { this.seat = seat; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public void setStatus(BookingStatus status) { this.status = status; }
    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }
    public void setConfirmedAt(Instant confirmedAt) {
        this.confirmedAt = confirmedAt;
    }
}
```

Explanation: `@Entity` maps to a table; `@Id` denotes PK; `GenerationType.UUID` generates UUID identifiers; `@CreationTimestamp` records creation; `@ManyToOne` maps many historical bookings to one seat through `seat_id`. `FetchType.LAZY` may defer loading the seat until accessed inside a persistence context. `eventId` and `userId` are scalar IDs because they belong to other services. A future question was to discuss why not blindly use `CascadeType.ALL`; no cascade was included in the snippet. No textbook snippet here is guaranteed to be compilable against the current repository (constructors, package names and schema may have evolved).

### 6.4 Repositories (PROPOSED exact names and signatures)

`SeatInventoryRepository.java`:

```java
package com.seatrush.booking.repository;

import com.seatrush.booking.entity.SeatInventory;
import com.seatrush.booking.entity.SeatStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface SeatInventoryRepository
        extends JpaRepository<SeatInventory, UUID> {
    List<SeatInventory> findByEventId(UUID eventId);
    List<SeatInventory> findByEventIdAndStatus(
            UUID eventId, SeatStatus status);
}
```

`BookingRepository.java`:

```java
package com.seatrush.booking.repository;

import com.seatrush.booking.entity.Booking;
import com.seatrush.booking.entity.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository
        extends JpaRepository<Booking, UUID> {
    Optional<Booking> findByUserIdAndIdempotencyKey(
            UUID userId, String idempotencyKey);
    boolean existsBySeat_IdAndStatus(UUID seatId, BookingStatus status);
}
```

Spring Data derives queries from repository method names, e.g. `findByEventId(UUID eventId)` corresponds conceptually to `SELECT * FROM seat_inventory WHERE event_id = ?`. Custom locking queries were planned later.

### 6.5 Next API planned (not yet shown implemented in initial chat)

Earlier proposed variant: `GET /api/v1/seats/{eventId}`. Latest version in that sequence: `GET /api/v1/events/{eventId}/seats`. Return seats and availability by event. No exact actual endpoint mapping was confirmed there.

```text
Postman / client -> SeatController -> SeatService
    -> SeatInventoryRepository -> PostgreSQL
    -> DTO/REST response
```

Next topics: DTOs, dependency injection, service layer, REST response and exception handling. User was asked to implement the entities/enums/repositories and run `BookingServiceApplication.java`; initial chat did not record boot results. Avoid treating the UI checklist as proof of a successful API request.

## 7. User questions and decisions — seat ownership and booking history

### Q1. When a seat is initially AVAILABLE, is the booked/held-by user null?

Answer: yes. The code uses temporary hold metadata, `heldByUserId` and `holdExpiresAt`, which are null for a freshly available seat. The subsequent clarification in this chat was that both are cleared when the seat becomes `SOLD`, with permanent purchaser identity stored in `bookings.user_id` on the `CONFIRMED` record.

| Seat status | `held_by_user_id` | `hold_expires_at` |
|---|---|---|
| `AVAILABLE` | NULL | NULL |
| `HELD` | UUID of temporary holder | Now + two minutes |
| `SOLD` | NULL | NULL |

**Historical distinction:** The original PDF and HLD used a generic `booked_by` on the seat, retained in `SOLD`. The later implementation discussion uses `held_by_user_id` as exclusively temporary hold metadata and clears it on sale. These are not identical semantics. The actual repository may use `locked_by_user` and `held_until` (later summaries). Verify behavior instead of renaming fields or applying the old check constraint blindly.

### Q2. Why does Booking contain `userId` as well as a ManyToOne seat reference which contains the holder's user ID?

The seat is the current operational state of a physical inventory item. The booking is a persistent record of one user's reservation attempt. A single seat may have many historical bookings, but only one active hold or confirmed record at a time.

The user explicitly asked for database tables to visualize the flow. The following are **illustrative database states from that explanation**, not a database dump or measured test. `S101`, `U101`, etc. are simplified IDs, not valid UUID literals.

#### State A: initial

`seat_inventory`

| id | event_id | seat_number | status | held_by_user_id |
|---|---|---|---|---|
| S101 | E1 | A1 | AVAILABLE | NULL |
| S102 | E1 | A2 | AVAILABLE | NULL |
| S103 | E1 | A3 | AVAILABLE | NULL |

`bookings`: empty.

#### State B: U101 holds A1

Illustrative request (not confirmed route):

```http
POST /api/v1/bookings/hold
Content-Type: application/json

{"seatId":"S101"}
```

Both changes belong to one local DB transaction: change seat to `HELD`, set holder and expiry, insert a `HELD` booking.

`seat_inventory`

| id | seat_number | status | held_by_user_id |
|---|---|---|---|
| S101 | A1 | HELD | U101 |
| S102 | A2 | AVAILABLE | NULL |
| S103 | A3 | AVAILABLE | NULL |

`bookings`

| id | seat_id | user_id | status |
|---|---|---|---|
| B501 | S101 | U101 | HELD |

#### State C: successful confirmation of U101 (alternative path)

Debit wallet in the integrated design, change `S101` to `SOLD`, booking B501 to `CONFIRMED`, clear temporary hold information.

`seat_inventory`

| id | seat_number | status | held_by_user_id |
|---|---|---|---|
| S101 | A1 | SOLD | NULL |

`bookings`

| id | seat_id | user_id | status |
|---|---|---|---|
| B501 | S101 | U101 | CONFIRMED |

The purchaser remains U101 in the booking even though temporary seat holder is null.

#### State D: expiry instead of confirmation (branch from State B)

U101 does not pay/confirm within two minutes: booking B501 becomes `EXPIRED`, seat becomes `AVAILABLE`, holder/expiry cleared. The old booking is not deleted.

`seat_inventory`

| id | seat_number | status | held_by_user_id |
|---|---|---|---|
| S101 | A1 | AVAILABLE | NULL |

`bookings`

| id | seat_id | user_id | status |
|---|---|---|---|
| B501 | S101 | U101 | EXPIRED |

#### State E: U202 now holds the same seat

`seat_inventory`

| id | seat_number | status | held_by_user_id |
|---|---|---|---|
| S101 | A1 | HELD | U202 |

`bookings`

| id | seat_id | user_id | status |
|---|---|---|---|
| B501 | S101 | U101 | EXPIRED |
| B502 | S101 | U202 | HELD |

#### State F: U202 confirms

`seat_inventory`

| id | seat_number | status | held_by_user_id |
|---|---|---|---|
| S101 | A1 | SOLD | NULL |

`bookings`

| id | seat_id | user_id | status |
|---|---|---|---|
| B501 | S101 | U101 | EXPIRED |
| B502 | S101 | U202 | CONFIRMED |

That is why both tables contain user identity during a hold and why the history persists after release. Merely passing the expiry timestamp does not deactivate the old booking for the partial unique index; its status must be changed to `EXPIRED` before a new active booking can be inserted.

### Q3. Additional check constraint suggested, then explicitly deferred

Assistant proposed:

```sql
ALTER TABLE seat_inventory
ADD CONSTRAINT chk_seat_hold
CHECK (
    (status = 'HELD'
        AND held_by_user_id IS NOT NULL
        AND hold_expires_at IS NOT NULL)
    OR
    (status IN ('AVAILABLE', 'SOLD')
        AND held_by_user_id IS NULL
        AND hold_expires_at IS NULL)
);
```

**DEFERRED by user:** “leave the improvement for now, i get the existance of user ids in both table”. Keep existing design; this extra check was not applied or tested in this conversation. Do not treat this as a mandatory immediate migration.

### Q4. Remove version to see the real race condition

**DECIDED:** The user wanted to eliminate `version` on SeatInventory temporarily to demonstrate one seat being held by two users, then solve with pessimistic and optimistic locking. The assistant agreed to remove:

```java
@Version
private Long version;
```

And remove `version BIGINT NOT NULL DEFAULT 0` from the initial schema or, if the migration had already run, a new migration:

```sql
ALTER TABLE seat_inventory DROP COLUMN version;
```

No migration version/name beyond V1 was established. Resetting an early local development DB was mentioned as an alternative, not executed in the thread. Reintroducing `@Version` was originally planned for a later comparison phase. Later summary indicates optimistic locking was skipped for the time being after pessimistic locking succeeded; see Appendix C.

### Q5. Will we run multiple instances to replicate production?

**DECIDED:** Yes. Multiple replicas of the same Booking Service share a PostgreSQL database. They do not use separate DBs for each replica. The initial illustration used instance 1 port 8081 and instance 2 port 8082, but 8082 was also the proposed Wallet port. No permanent per-instance port allocation was decided; inspect actual app/run configuration.

```mermaid
flowchart TD
    C[Concurrent users] --> G[Gateway / load balancer]
    G --> B1[Booking instance A: JVM 1]
    G --> B2[Booking instance B: JVM 2]
    B1 --> DB[(Same PostgreSQL booking DB)]
    B2 --> DB
```

| Strategy | Single JVM | Multiple JVMs |
|---|---|---|
| No application lock | Race possible | Race possible |
| `ReentrantLock` per seat | Coordinates threads in that JVM (with correct commit boundary) | Independent maps/locks cannot coordinate across JVMs |
| Pessimistic DB lock | Shared row lock serializes transactions | Same database coordinates both instances |
| Optimistic DB lock | Version conflict detects stale write | Version comparison still works across replicas |

The initial thread ends with this planned sequence: one instance no lock → concurrent thread test → ReentrantLock → two instances demonstrating local-lock limitation → pessimistic → optimistic → compare performance. No concurrency results were shown in this initial chat; later results are separately summarized in Appendix C.

## 8. LLD — booking lifecycle and concurrency experiments (blueprint)

### 8.1 State machine

```mermaid
stateDiagram-v2
    [*] --> AVAILABLE
    AVAILABLE --> HELD: hold succeeds
    HELD --> SOLD: valid confirmation and payment success
    HELD --> AVAILABLE: expiry / cancellation / definitive payment failure
```

Booking transitions: new `HELD` → `CONFIRMED` or `EXPIRED` / `CANCELLED` / `PAYMENT_FAILED`. The final payment orchestration design also proposed `PAYMENT_PENDING`; it is not in the early BookingStatus enum or original V1 check and is not confirmed implemented. Early confirmation was deliberately possible without Wallet while learning lifecycle/locks, then Wallet integration would change the final sale rule.

### 8.2 Hold request

Planned transaction:

1. Authenticate/authorize (later JWT); extract user identity.
2. Begin transaction; find seat (using the strategy presently under test).
3. Validate seat exists, matches event and is `AVAILABLE`.
4. Mark `HELD`, assign temporary holder and expiry of two minutes.
5. Insert booking record in `HELD` with its user, seat and idempotency key.
6. Commit. Return 201 with booking ID and hold details.
7. Later, insert an outbox record in the same transaction if a domain event is required.

Confirm, release/expiry and cancellation need to coordinate with the same seat row. All of the HLD lock-based paths were to read the booking's `seatId`, lock the seat row first, load/recheck booking owner, status and expiry, make changes and commit. Keep global lock order seat → booking to avoid unnecessary deadlocks. Idempotent confirm returns the prior successful result when applicable; expired booking must not become sold. Expiry job findings can be stale and must be rechecked under the lock.

### 8.3 No-lock baseline and 500-request experiment

The race is read-check-write, not simply two requests arriving at once:

```text
T1: read S101 AVAILABLE              T2: read S101 AVAILABLE
T1: check passes                    T2: check passes
T1: write HELD by U101              T2: write HELD by U202
T1: insert booking B501             T2: insert booking B502
T1: commit                          T2: commit (or fails if DB constraint applies)
```

With neither version checking nor the active-booking index, the seat may show the last writer's holder even though both logical bookings exist. The unique index can instead reject one insert; it does not prove application locking works. PostgreSQL still inherently takes write locks during updates; “no lock” in the experiment means no explicit application strategy or conflict detection guarding the read/check/update invariant. A run can also happen to serialize naturally; a race is not guaranteed on every trial.

The HLD concurrency harness pseudocode (not confirmed test source):

```java
int workers = 500;
ExecutorService pool = Executors.newFixedThreadPool(workers);
CountDownLatch ready = new CountDownLatch(workers);
CountDownLatch start = new CountDownLatch(1);
CountDownLatch done = new CountDownLatch(workers);

// For each worker:
// pool.submit(() -> {
//     ready.countDown();
//     start.await();
//     call hold API for the same seat;
//     record status/result;
//     done.countDown();
// });

// ready.await(); start.countDown(); done.await(); pool.shutdown();
// Assert exactly one successful hold and one active booking after a fix.
```

The 500-call test should survive each learning phase. For the larger 10,000-request plan, the HLD recommended bounded concurrency rather than 10,000 Java threads. Both one-seat contention and 100-seat distribution were planned. No measured throughput/latency values were provided.

### 8.4 ReentrantLock phase

One lock per seat in `ConcurrentHashMap`:

```java
Lock lock = lockRegistry.computeIfAbsent(seatId,
        id -> new ReentrantLock());
boolean acquired = lock.tryLock(2, TimeUnit.SECONDS);
if (!acquired) throw new SeatUnavailableException();
try {
    // local critical section, including transaction completion
} finally {
    lock.unlock();
}
```

The user specified `lock()`, `tryLock(timeout)`, `lockInterruptibly()` and fairness as separate learning variants. `ReentrantLock` is JVM-local. The crucial user requirement: release only after transaction commits/rolls back. In a Spring proxied `@Transactional` method the method body returns before the interceptor commits; an unlock in that body can allow another thread to enter while the first update remains uncommitted. The HLD proposed either an outer lock coordinator invoking a separate proxied transactional bean or a transaction-completion synchronization. Do not assume the specific variant was implemented without reading the repository. Map lifecycle/memory growth was noted as a concern.

### 8.5 Pessimistic locking

Original HLD example name (not verified repository signature):

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select s from Seat s where s.id = :id")
Optional<Seat> findByIdForUpdate(Long id);
```

The operational schema snippet uses UUID and `SeatInventory`, so the actual signature may differ. Concept is to lock the target DB row with `PESSIMISTIC_WRITE`, normally represented in PostgreSQL by a query with a locking clause such as `FOR UPDATE`. Second transaction waits, then rechecks fresh status. Keep transactions short; do not wait on remote wallet HTTP or Kafka with a DB lock held. The design proposed mapping lock timeouts to a controlled conflict (409, later HLD mentioned 423 as alternative); exact mapping is not established.

```mermaid
sequenceDiagram
    participant A as User A
    participant B as User B
    participant S as Booking
    participant P as PostgreSQL
    A->>S: Hold S101
    S->>P: Tx A lock S101 / read AVAILABLE
    B->>S: Hold S101
    S->>P: Tx B attempts same row lock; waits
    S->>P: Tx A sets HELD and inserts booking; commit
    S-->>A: 201 HELD
    P-->>S: Tx B acquires row; sees HELD
    S-->>B: 409 unavailable
```

### 8.6 Optimistic vs other PostgreSQL behaviors

`@Version` creates a version-based update condition. A and B both read 7; A updates successfully to 8; B's update of version 7 affects zero rows and triggers optimistic conflict. Handle via 409 or bounded retry in a separate valid transaction as appropriate. High contention may be expensive with retries. This was a planned comparative experiment, not a measured result; later summary says deferred.

| SQL feature | Existing design purpose |
|---|---|
| `FOR UPDATE` | Wait for a specific row, serialize transition and recheck |
| `FOR UPDATE SKIP LOCKED` | Hold any free seat; skip currently locked candidates; worker coordination |
| `FOR UPDATE NOWAIT` | Fail immediately if the desired row is locked |
| `SET LOCAL lock_timeout = '...'` | Bound statement lock waiting |

The HLD proposed deterministic ordering for available-seat selection, with no result mapped to 409. Skipped locks can mean temporary unavailability rather than permanent absence of inventory. No actual `SKIP LOCKED`, `NOWAIT` or timeout test outcome was confirmed.

### 8.7 Expiry job

Target: run periodically (original spec `HoldExpiryJob` every 10 seconds; HLD proposed every 5–10 seconds), find expired held records, use bounded batches, recheck state/time under seat-first lock, transition booking to `EXPIRED`, restore `AVAILABLE` and clear temporary ownership. Each item in its own transaction was proposed to avoid rolling back an entire batch for one failing item; candidate selection/claiming must not contradict seat-first order. Multi-instance workers must coordinate via DB locks/status checks. Earlier expected behavior was that a seat may remain `HELD` until the job runs, while confirmation must reject an expired hold even before the job runs. Scheduler implementation details and code were not available in the initial chat; later discussions are listed separately.

## 9. LLD — Wallet, payment coordination and money correctness (blueprint)

Wallet target entities: `Wallet`, `WalletTransaction`, `TransactionType`; ledger balances use `BigDecimal` and PostgreSQL `NUMERIC`. Wallet one per user, amount positive, `balance >= 0`, no self-transfer. Balance mutation and ledger entries in one local transaction; immutable ledger (compensate, do not edit). References to bookings are scalar IDs across service boundary.

Proposed schema names/columns from HLD (not applied DDL):

```text
wallet(id, user_id UNIQUE NOT NULL, balance NUMERIC(14,2) CHECK(balance >= 0),
       version, created_at)
wallet_transaction(id UUID, wallet_id FK, amount NUMERIC(14,2) CHECK(amount > 0),
       type CREDIT/DEBIT, reference_type, reference_id,
       idempotency_key UNIQUE NOT NULL, created_at)
processed_message(message_id UUID PRIMARY KEY, processed_at)
```

The debit proposal used both a reference and a unique key, e.g. `Idempotency-Key: booking-payment:{bookingId}`. Lock wallet row, check amount and balance, insert ledger entry, change balance and commit. Retry same key/same payload returns original outcome; same key with incompatible payload is conflict. No real Wallet code in initial conversation.

Two-wallet gifting/transfer exercise as user requested:

```text
Unsafe lock order:
  Tx A holds wallet 10 and waits for wallet 20
  Tx B holds wallet 20 and waits for wallet 10
  PostgreSQL detects deadlock and aborts one transaction.

Proposed fix: both transactions lock [10, 20] in ascending ID order,
  perform paired debit/credit ledger changes in the local transaction,
  and verify total funds are conserved.
```

The user requested actually observing the deadlock before fixing it, not simply implementing the safe order. No deadlock test or ledger outcome was recorded in the initial thread.

### Cross-service confirmation design

The main business flow is user confirmation → debit → `SOLD` → `BookingConfirmed`. HLD recommended avoiding an open Booking DB transaction across Wallet HTTP calls. The proposed two-local-transaction sequence (not confirmed as implementation):

```mermaid
sequenceDiagram
    participant C as Client
    participant B as Booking
    participant D as Booking DB
    participant W as Wallet
    participant K as Kafka
    C->>B: Confirm held booking
    B->>D: Lock seat; verify owner/state/time; mark payment pending; commit
    B->>W: Debit using stable idempotency key
    W-->>B: Success / definitive failure / unknown outcome
    alt successful debit and valid booking
        B->>D: Lock/recheck; SOLD + CONFIRMED + outbox; commit
        B-->>C: Confirmation
        B->>K: Publish BookingConfirmed via outbox
    else definitive failure
        B->>D: Lock/recheck; release; terminal failure; commit
    else ambiguous outcome
        B->>W: Resolve same debit key / status; reconcile or compensate
    end
```

A `PAYMENT_PENDING` booking and bounded payment-processing grace period were proposed to resolve expiry/payment races, not added to the initial enum/schema. Late success must not sell a seat already reassigned to another customer. If a debit succeeds but booking finalization fails, compensate via idempotent credit/refund. Network timeout cannot prove debit failure. HLD mentions recovery worker, querying debit status by the same idempotency key, and a bounded pending deadline, but the exact timeout/release/reconciliation policy is not decided or tested in this initial conversation. Do not assume a remote timeout permits immediate seat release and permanent success of all financial invariants. No distributed ACID transaction across services; local atomic transactions plus eventual consistency and compensation were the design intent.

## 10. LLD — security, Gateway, Redis, Kafka and reliability (blueprint)

### 10.1 JWT initially by hand, Keycloak later

Auth flow: register with hashed password (BCrypt or Argon2id proposed; original spec specifically BCrypt), verify credentials, issue short-lived RS256 access JWT with `kid`, `sub`, `iss`, `aud`, `exp`, `iat`, role claims. Refresh tokens opaque, high entropy, stored only hashed, rotate each use, old token revoked; revoke on logout/reuse detection. Original spec values: access 15 minutes, refresh 7 days; HLD examples say access 10–15 min, longer refresh. Exact durations must be confirmed in code. JWKS path `/.well-known/jwks.json` exposes public keys, not private key. Key rotation proposed overlapping published old/new public keys until old signed tokens expire.

Gateway and downstream services validate signature, allowed algorithm, issuer, audience, expiry, and `nbf` if present. Reject tampered/expired/wrong-audience tokens and `alg=none`. Map roles to USER/ADMIN. Ownership check separate from authentication/role check. Never trust a forged user ID header or body. A proposed Spring Security resource-server property was `spring.security.oauth2.resourceserver.jwt.issuer-uri` (original immediate-Keycloak example `http://keycloak:8080/realms/seatrush`, illustrative; actual issuer/network must be inspected). Keycloak migration will replace custom Auth issuer and claim mapping. User registration/profile provisioning, role mapping, stable subject mapping and client setup remain to be implemented/verified. Authorization Code + PKCE for user-facing client and client credentials for machine identity were proposed. No actual SeatRush JWT implementation proven by initial thread.

### 10.2 Rate limiter

User explicitly wants a hand-built Java token bucket first (another `ReentrantLock` exercise), then move shared state to Redis with Lua or compare Gateway `RequestRateLimiter`.

```text
bucket: tokens, last_refill_timestamp
on request at now:
  elapsed = now - last_refill_timestamp
  tokens = min(capacity, tokens + elapsed * refill_rate)
  if tokens >= request_cost: decrement, allow
  else reject HTTP 429 (Retry-After where appropriate)
```

Rate-limit login by IP (HLD also discussed account identifier), booking by JWT `sub`. Event browsing has separate higher quota; no actual quota numbers decided. Java-local buckets do not share state among Gateway replicas; Redis atomic refill-and-consume solves that. Redis is not a substitute for DB correctness. Explicit fail-open/closed policy on Redis outage was mentioned but not selected. No limiter tests were reported in the initial thread.

### 10.3 Kafka and outbox

Planned topic names in revised HLD: `booking.events`, `wallet.events`, optionally `notification.events`. Event examples: `SeatHeld`, `BookingConfirmed`, `BookingExpired`, `SeatReleased`, `WalletDebited`, `WalletCredited`. Notification initially logs a confirmation. Exact topic names, serialization configuration, producer/consumer classes and broker addresses not confirmed. Earlier draft also mentioned `payment.events` and `notification.commands`; they are conceptual options, not agreed existing topics.

Proposed `BookingConfirmed` envelope:

```json
{
  "messageId": "uuid",
  "eventType": "BookingConfirmed",
  "occurredAt": "2026-12-10T14:30:00Z",
  "aggregateType": "Booking",
  "aggregateId": "booking-uuid",
  "aggregateVersion": 3,
  "correlationId": "request-correlation-id",
  "payload": {
    "bookingId": "booking-uuid",
    "eventId": 42,
    "seatId": 1007,
    "seatCode": "A-17",
    "userId": "auth-subject",
    "amount": 1499.00,
    "currency": "INR"
  }
}
```

The example numeric event/seat IDs reflect earlier HLD, not the later UUID example or actual schema. Design outbox columns: `id`, `aggregate_type`, `aggregate_id`, `event_type`, `payload JSONB`, `created_at`, `published_at`, `attempts`. Planned flow is update local state and insert outbox in one transaction → commit → poll publish pending records → broker ACK → mark published. A crash between broker acknowledgement and mark can result in duplicate events; treat delivery as at-least-once, dedup by `messageId` and `processed_message` unique key transactionally with the durable consumer effect, acknowledge offset afterward. Exact external notification delivery guarantees are separate from durable dedup. Bounded retries/DLQ were design suggestions. No claim of end-to-end exactly-once merely because producer idempotence exists.

### 10.4 Reliability

Circuit breaker around Booking→Wallet remote call; states `CLOSED` (normal), `OPEN` (fail fast during recovery period), `HALF_OPEN` (limited probes). Timeout bounds calls; retry with backoff only after safe idempotent operation; bulkhead limits concurrent calls to dependency; rate limiter controls inbound volume. Specific Resilience4j configuration values were not present in initial chat.

| Failure | Intended behavior from design (not measured) |
|---|---|
| Booking crash before commit | PostgreSQL rolls back |
| Booking crash post-commit pre-publish | Outbox persists event to send later |
| Wallet unavailable before debit | Pending/held state recovered, released based on policy |
| Debit succeeded but response lost | Same key/status query; no second debit |
| Late success after valid hold lost | Compensate rather than sell someone else's seat |
| Kafka down | Outbox backlog persists |
| Notification unavailable | Consumer catches up from Kafka |
| Redis down | Policy must be explicit, not yet chosen |
| Two expiry workers | Row lock + state recheck prevents double transition |
| Auth down | No new login/refresh; cached key may allow valid existing JWTs |

Bulkhead and explicit Feign timeouts were later deferred (see Appendix C). Do not convert this proposed table into “tests passed”.

## 11. HLD/LLD target code structure and contracts (not a repository inventory)

### 11.1 Proposed monorepo components

`../../docker-compose.yml`, `.env.example`, `infra/` (or the actual early `../../docker`), PostgreSQL init scripts, optional Keycloak realm export, `api-gateway/`, `../../discovery-server`, `auth-service/`, `user-service/`, `event-service/`, `../../booking-service`, `../../wallet-service`, `notification-service/`, scripts, docs/ADRs/diagrams, Postman collection. Preserve actual repo tree; do not create all these folders before checking it.

HLD package/class names recorded (design suggestions only):

| Service | Proposed class names grouped by layer |
|---|---|
| Auth | `SecurityConfig`, `JwtKeyConfig`, `PasswordEncoderConfig`; `AuthController`, `JwksController`; `RegisterRequest`, `LoginRequest`, `RefreshRequest`, `TokenResponse`; `Credential`, `RefreshToken`, `SigningKeyMetadata`; `CredentialRepository`, `RefreshTokenRepository`; `RegistrationService`, `LoginService`, `TokenService`, `RefreshService`; `RsaKeyProvider`, `JwtIssuer`, `JwksBuilder`; `AuthException`, `GlobalExceptionHandler` |
| User | `UserController`, `InternalUserController`; `UserProfileRequest`, `UserProfileResponse`; `UserProfile`, `UserProfileRepository`, `UserProfileService`, `CurrentUser` |
| Event | `EventController`, `AdminEventController`; `CreateEventRequest`, `EventResponse`, `SeatMapResponse`; `Event`, `Venue`, `Section`, `SeatTemplate`; `EventRepository`, `SeatTemplateRepository`; `EventService`, `SeatMapService`, `InventoryProvisioner`; optional `EventPublishedProducer` |
| Booking (HLD variant) | `SecurityConfig`, `JpaConfig`, `SchedulingConfig`; `BookingController`, `InventoryController`, `AdminBookingController`; `HoldSeatRequest`, `HoldResponse`, `BookingResponse`; `Seat`, `Booking`, `BookingStatus`, `SeatStatus`; `SeatRepository`, `BookingRepository`; `HoldService`, `ConfirmService`, `CancelService`, `ExpiryService`; `HoldStrategy`, `NoLockStrategy`, `ReentrantStrategy`, `PessimisticStrategy`, `OptimisticStrategy`; `OutboxRepository`, `OutboxPublisher`, `BookingEventConsumer`, `HoldExpiryScheduler`; `SeatUnavailable`, `HoldExpired`, `BookingNotOwned` |
| Wallet | `WalletController`, `InternalWalletController`; `DebitRequest`, `CreditRequest`, `TransferRequest`; `Wallet`, `WalletTransaction`, `TransactionType`; `WalletRepository`, `WalletTransactionRepository`; `WalletService`, `DebitService`, `TransferService`; `IdempotencyService`, `ProcessedMessageRepository`; `InsufficientFunds`, `DuplicateOperation` |
| Notification | `BookingEventListener`, `NotificationService`, `NotificationLog`, optional `NotificationLogRepository` |

Original PDF used different names (`Seat`, `ReentrantLockStrategy`, `HoldExpiryJob`, `BookingApplication`); the initial implementation discussion instead used `SeatInventory`, `SeatInventoryRepository` and `BookingServiceApplication`. These are recorded deliberately as historical variants, not instructions to rename existing code.

### 11.2 Revised HLD API table (PROPOSED)

| Method/path | Auth | Request or expected action |
|---|---|---|
| `POST /api/auth/register` | Public | email/password, 201 |
| `POST /api/auth/login` | Public | email/password, access+refresh, 200/401 |
| `POST /api/auth/refresh` | Refresh token | rotated pair, 200/401 |
| `POST /api/auth/logout` | Auth / refresh | 204 |
| `GET /.well-known/jwks.json` | Public | public keys, 200 |
| `GET /api/users/me` | USER | profile 200 |
| `PATCH /api/users/me` | USER | change profile 200 |
| `GET /api/events` | Public | paginated/filterable events |
| `GET /api/events/{id}/seats` | Public | availability |
| `POST /api/admin/events` | ADMIN | event + seat map, 201 |
| `POST /api/bookings/holds` | USER | eventId/seatId, no userId after auth; 201/404/409 |
| `POST /api/bookings/holds/any` | USER | eventId, no seat ID; 201/409 |
| `POST /api/bookings/{id}/confirm` | Owner | Idempotency-Key; 200/404/409/503 |
| `DELETE /api/bookings/{id}` | Owner/ADMIN | release HELD; 204/404/409 |
| `GET /api/bookings/me` | USER | paginated bookings |
| `GET /api/wallets/me` | USER | wallet |
| `POST /api/internal/wallets/{userId}/debit` | Service | amount/bookingId/idempotency key |
| `POST /api/internal/wallets/{userId}/credit` | Service | amount/reference/idempotency key |
| `POST /api/wallets/transfer` | USER | toUserId/amount/key, 200/400/409 |

The HLD's debit contract example also used `POST /internal/wallets/{userId}/debits` (different path from API table). Initial booking examples used `/api/v1/bookings/hold`, `/api/v1/seats/{eventId}` or `/api/v1/events/{eventId}/seats`. Actual endpoint names/methods must be read from controllers. No exact confirm/release route was supplied in later excerpts. Do not introduce new endpoint aliases based on this ambiguity.

Proposed error shape:

```json
{
  "type": "about:blank",
  "title": "Seat unavailable",
  "status": 409,
  "detail": "The requested seat is no longer available.",
  "instance": "/api/bookings/holds",
  "correlationId": "..."
}
```

Use DTOs rather than return raw JPA entities; `@Transactional` service boundaries; Bean Validation; Flyway; UTC `Instant`/`TIMESTAMPTZ`; `BigDecimal`; correlation IDs. These were design guidelines, not verified current conventions.

### 11.3 Container deployment and configuration variants

HLD suggested one PostgreSQL host with separate DBs, Redis, Kafka (modern KRaft or legacy distribution if required), Eureka, Gateway, application services, later Keycloak. Sample ports: Gateway 8080, Eureka 8761, Auth 8083, User 8084, Event 8085, Booking 8081, Wallet 8082, Notification 8086. These are proposed defaults, not discovered ports. Use Compose service DNS inside containers; host and Kafka internal/external listeners differ; use named volumes and health checks. `docker compose down -v` deletes stored volumes; no reset is authorized by this document.

Excerpt of conceptual Docker config (from HLD; DB URL name is illustrative):

```yaml
spring:
  datasource:
    url: jdbc:postgresql://postgres:5432/booking_db
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  kafka:
    bootstrap-servers: kafka:9092
eureka:
  client:
    service-url:
      defaultZone: http://eureka-server:8761/eureka/
```

The actual initial DB was `booking`, so use actual service configs. Do not apply the illustrative `booking_db` value as a migration or configuration change.

## 12. Testing and expected results (not measured unless marked)

The initial design recommended Postman for manual API verification, JUnit/Mockito, Testcontainers with real PostgreSQL/Kafka/Redis, MockMvc/RestAssured, ExecutorService/CountDownLatch and eventually k6/JMeter. Actuator health/readiness, structured logs with correlationId, booking ID, seat ID, user subject, idempotency key, message ID; do not log passwords or tokens. Later metrics: hold success/conflicts, latency, DB lock waits and deadlocks, consumer lag, outbox backlog, 429s, circuit breaker state, wallet outcomes. Prometheus/Grafana/OpenTelemetry were future suggestions, not completed.

| Test | Expected from blueprint | Initial-chat actual result |
|---|---|---|
| PostgreSQL DB list | `booking` and `wallet` exist | CONFIRMED by user |
| Boot Booking Service / Flyway | Schema applied, Hibernate validates | No startup output supplied |
| Fetch event seats | Availability list | No result supplied |
| 500 requests for same seat without lock | Race possible / deliberately demonstrate | Not executed or reported in this thread |
| 500 requests with JVM lock | One winner per JVM | Not reported in this thread |
| Two JVMs with local locks | Can race | Not reported in this thread |
| Two JVMs with DB lock | One active winner | Not reported in this thread |
| Optimistic version conflict | Stale update rejected | Not reported; version removal decided |
| Any seat | Skip locked; take available | Not reported |
| Confirm before expiry | Confirm/SOLD after applicable payment | Not reported |
| Confirm after expiry | 409 in spec; expired state/release, not sale | Not reported |
| Repeated confirm | Prior outcome, no duplicate effect | Not reported |
| Confirm vs cancel/expiry | Only valid transition wins | Not reported |
| Wallet transfers both directions | Reproduce deadlock then sorted locks conserve money | Not reported |
| Duplicate debit | Only one financial effect | Not reported |
| Wallet service killed | Eventually no permanent HELD, reconcile debit | Not reported |
| Kafka replay/outage | Durable outbox, idempotent handling | Not reported |
| Expired/tampered/wrong-audience JWT | 401 | Not reported |
| USER admin API | 403 | Not reported |
| Rate-limit overflow | 429, shared between Gateway replicas | Not reported |
| 10,000 requests/100 seats | Exactly 100 sales in stated valid test scenario | Not reported |

See Appendix C for later user-reported testing and errors. Do not use proposed sample table IDs or expected HTTP codes as actual outputs.

## 13. Initial conversation final checkpoint and pending tasks

**Confirmed:** Initial project is set up in IntelliJ; PostgreSQL Docker configuration and both `booking` and `wallet` databases exist. User understood separation of temporary seat holder and permanent booking history. They chose to defer extra seat/hold constraint, remove the optimistic version for the unsafe baseline, and run multiple Booking instances later.

**Not verified at that checkpoint:** the exact migration and entity code applied, actual current schema, running service logs, endpoint implementation, 500-thread race, locks, wallet behavior, expiry scheduler, security, Redis/Kafka, Eureka/Gateway, outbox, performance. The conversation's proposed immediate next step was to finish/verify the entities and repositories, create seat availability and no-lock hold APIs and test the race; however, later conversations indicate significant progress, so do not restart from this checkpoint without comparing the existing repo.

## Appendix A — Original PDF stage numbering, schema, API and tests

This is useful if Codex encounters old phase references, class names or migrations. The PDF was the pre-expansion specification, not the latest runtime design.

### Original stage numbers

| Stage | Build | Original done condition |
|---|---|---|
| 1 | `auth-service` | Register/login/refresh/logout pass |
| 2 | `booking-service` with security, strategy none | Reproduce double booking |
| 3 | `ReentrantLock` | One winner on one instance, failure on two |
| 4 | DB locks, confirm/cancel/expiry | Booking scenarios pass |
| 5 | `wallet-service` | Transfers conserve total balance |
| 6 | Gateway, Eureka, rate limiter | Excess requests receive 429 |
| 7 | Payment, circuit breaker, Kafka, outbox | No seat sold without exactly one debit |

Original PDF `V1__init.sql` used `event`, `seat`, `booking` with BIGINT identities, a check retaining `booked_by` on HELD/SOLD, and seeded `Launch Concert` at `City Arena` plus 100 seats priced 999.00 via `generate_series(1, 100)`. Original `../../docker/init.sql` included `CREATE DATABASE auth;` and `CREATE DATABASE wallet;`. The actual user's initial script only showed Wallet creation. The PDF specified adding the following after Stage 4, once duplicate test rows were cleared:

```sql
-- V2__one_active_booking.sql (original specification)
CREATE UNIQUE INDEX one_active_booking_per_seat
ON booking (seat_id) WHERE status IN ('HELD', 'CONFIRMED');
```

Do not conflate this index with the later `uk_active_booking_seat` on `bookings(seat_id)` included in the proposed V1. Similarly, the revised HLD used index `uq_one_active_booking_per_seat` in a different illustrative schema. Current migration history is authoritative.

### Original PDF classes and method-independent structure

- Auth: `AuthApplication.java`, `SecurityConfig`, `KeyConfig`, `AdminSeeder`, `AuthController`, `JwksController`, `RegisterRequest`, `LoginRequest`, `RefreshRequest`, `TokenResponse`, `User`, `Role`, `RefreshToken`, `UserRepository`, `RefreshTokenRepository`, `AuthService`, `TokenService`, `EmailTakenException`, `InvalidTokenException`, `GlobalExceptionHandler`.
- Booking: `BookingApplication.java`, `SecurityConfig`, `SchedulingConfig`, `EventController`, `BookingController`, `AdminController`, `HoldRequest`, `HoldAnyRequest`, `CreateEventRequest`, `EventResponse`, `SeatResponse`, `BookingResponse`, `Event`, `Seat`, `Booking`, `SeatStatus`, `BookingStatus`, `EventRepository`, `SeatRepository`, `BookingRepository`, `EventService`, `BookingService`, `AnySeatService`, `HoldExpiryJob`, `HoldStrategy`, `NoLockStrategy`, `ReentrantLockStrategy`, `PessimisticStrategy`, `OptimisticStrategy`, `SeatUnavailableException`, `NotFoundException`, `InvalidStateException`, `GlobalExceptionHandler`.
- Wallet: `Wallet`, `WalletTransaction`, `WalletService`, `TransferService`.
- Tests: `ConcurrentHoldTest.java`, `BookingLifecycleTest.java`, `SecurityRulesTest.java`.

### Original PDF endpoints (historical)

- `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET /.well-known/jwks.json`.
- `GET /api/events`, `GET /api/events/{id}/seats` (response includes `mine`).
- `POST /api/bookings/hold?strategy=none` with `eventId`, `seatId`; learning strategy values `none`, `reentrant`, `pessimistic`, `optimistic`.
- `POST /api/bookings/hold-any`, `POST /api/bookings/{id}/confirm`, `DELETE /api/bookings/{id}`, `GET /api/bookings/me`.
- `POST /api/admin/events` with name, venue, startsAt, seatCount, price; `GET /api/admin/events/{id}/seats` includes `bookedBy`.
- `POST /api/wallets`, `GET /api/wallets/{id}`, `POST /api/wallets/{id}/topup` with amount, `POST /api/wallets/transfer` with fromWalletId, toWalletId, amount.

Strategy query parameter is for learning only in the original spec; newer HLD recommended restricting strategy selection to a test/profile rather than exposing it publicly. Exact implementation is unknown in this thread.

### Original spec test details

- Registration: invalid email/password under 8 chars → 400; duplicate email → 409 (concurrent duplicate one 201, one 409); wrong/unknown/disabled login → same 401 message. Refresh rotation revokes old; expired/unknown → 401; revoked token reused → revoke all user refresh tokens and return 401; revocation must commit even on 401. Logout twice → 204 both.
- Missing/expired/altered token → 401; admin endpoint as USER → 403; another user's booking/wallet → 404.
- Hold available → 201; HELD/SOLD → 409; missing/wrong event → 404; two concurrent holds intended one 201/one 409 after fix; repeated non-idempotent hold → 409; lock wait timeout → 409; no available seat → 409. Later idempotency discussion changes repeated requests with the same key to a replay of existing outcome rather than a second operation; inspect implementation.
- Confirm in time → 200; repeat confirm → 200/no change; confirm past expiry even before job → 409; confirm cancelled → 409; cancel held → 204/release; repeat cancel → 204; cancel confirmed → 409; confirm/expiry or cancel race → lock winner changes state. Hold can conflict until next worker tick (original spec about 10 seconds).
- Crash during hold → rollback; restart releases due holds; two JVMs with local lock can double-book; DB lock gives one winner; two expiry workers recheck under row lock.
- Second wallet for same user → 409; amount nonpositive or self-transfer → 400; insufficient funds → 409; concurrent spending prevents negative balance; A→B and B→A deadlock avoided by lower ID first.

All were expected scenarios, not execution evidence from the PDF.

## Appendix B — Deferred and optional design items

Explicit in initial thread: additional `chk_seat_hold` constraint paused; `@Version` removed temporarily for race experiment; full frontend, provider payment integration, Kubernetes/multi-region, complex analytics, real notification provider, production monitoring enhancements are not initial core requirements. Draft extensions such as waiting room/virtual queue, pricing tiers, promo codes, CDC/outbox with Debezium, schema registry, tracing and fraud/purchase limits were suggestions to consider after core completion, not user requests to implement immediately. Later deferment of optimistic comparison, bulkhead and explicit Feign timeouts is recorded in Appendix C.

## Appendix C — Later SeatRush follow-up summaries (separate from initial-thread evidence)

**Evidence limitation:** Related follow-up conversations (Project Design Follow up - 2 and - 3, and checklist) are represented here by available excerpts and user-context summaries, not their complete transcripts or code. This appendix prevents Codex from confusing an older design checkpoint with more recent progress. If there is a conflict, inspect the real repo, ask the user if necessary, and use exact source files/test evidence over the summaries. The exact latest implementation phase numbers, endpoint mappings, Feign client names, services and class signatures are unavailable in the initial transcript. Do not manufacture them.

### C.1 Later reported progress (December 2026)

| Area | Reported status in later context | Evidence / limitation |
|---|---|---|
| Booking hold/confirm/release endpoints | Implemented and manually tested in Postman | Later context summary; exact paths/payloads not provided here |
| Seat holds | Two minutes; HELD booking created; expiry releases seat and marks booking EXPIRED | Reported behavior; actual field/method names verify |
| Version | Removed for unsafe double-booking experiment | Later summary corroborates the initial explicit decision |
| No-lock race | Observed unique-index violation and later both requests returned 201 | See C.2; no raw complete concurrent test log |
| ReentrantLock | Phase tested | Exact class/method and variant coverage unknown |
| Pessimistic locking | JPA lock implemented and reported working | User asked why query not literally `SELECT FOR UPDATE`; no actual repository method name supplied |
| Two URLs concurrency harness | Test file requested and used | Exact URLs, ports, thread counts/metrics and whether both instances were proven in every scenario unknown |
| Idempotency | Implemented; issue reported solved after tests | `handleExistingBooking` explicitly named; exact signature unknown |
| Expiry scheduler | Auto-expiry and batch handling discussed/requested | Summary indicates work on scheduler; inspect exact implementation and completion status |
| Confirm endpoint pessimistic locking | Discussed as a next step at one checkpoint | Later implementation status must be reconciled against source, not assumed |
| Wallet | Balance/debit/refund intended; Booking-to-Wallet integration discussed | Exact current client/debit/refund code and test outcomes not available from this conversation |
| Eureka | Checklist conversation indicates already done | Later summary/user refers to existing Eureka; no startup or registry evidence here |
| Circuit breaker | Reported completed in follow-up -3 (Dec 22) | No values, exact annotation/client names or full test evidence here |
| Feign | User asked when to use it; had used RestTemplate earlier | Verify repository and remote call configuration; no exact Feign class confirmed |
| Optimistic lock | Explicitly skipped for now after pessimistic lock | DEFERRED, do not silently reintroduce now |
| Bulkhead | Explicitly deferred Dec 22; revisit at end | DEFERRED by user |
| Feign timeout tuning | Explicit tuning deferred Dec 22 | DEFERRED |
| Redis, RabbitMQ, Kafka | User asked when they would be implemented in later checklist | User question; actual current installation/usage unknown. RabbitMQ was not an original core service requirement, and no adopted architecture for it was established here. |
| JWT, Spring Security, Keycloak | Planned in SeatRush design; prior Keycloak client-credentials learning in separate context | Do not equate separate learning example with finished SeatRush Auth |
| Final acceptance load test | Not evidenced in supplied excerpts | No measured 10k/100, throughput, balance reconciliation or Wallet-kill result supplied |

### C.2 Later errors, race observations and explanations

1. **Duplicate active booking constraint violation** during unsafe concurrent test:

   ```text
   ERROR: duplicate key value violates unique constraint "uk_active_booking_seat"
   Key (seat_id)=(2222….) already exists.
   ```

   Reported one run: user A HTTP 500, user B HTTP 201. The constraint prevented the second conflicting active row but the request failed at DB level rather than a handled business conflict. Later reported a run where both returned 201, illustrating the race. Exact schema/index changes between trials were not provided. Do not infer whether the index had been dropped, changed, or a different test setup used; verify. User also observed seat inventory `locked_by_user=3333…` rather than `1111…` after a concurrent test and asked why. This is consistent with an unprotected last-writer overwrite, but the actual write order/booking rows are not preserved here. Do not claim those details beyond the observed mismatch.

2. **Hibernate lazy loading error** reported in follow-up -2:

   ```text
   Could not initialize proxy [com.micro.booking_service.entity.SeatInventory#22222222-2222-2222-2222-222222222222] - no session
   at org.hibernate.proxy.AbstractLazyInitializer.initialize(AbstractLazyInitializer.java:178) ~[hibernate-core-7.4.15.Final.jar:7.4.15.Final]
   at org.hibernate.proxy.AbstractLazyInitializer.getImplementation(AbstractLazyInitializer.java:348) ~[hibernate-core-7.4.15.Final.jar:7.4.15.Final]
   at org.hibernate.proxy.pojo.bytebuddy.ByteBuddyInterceptor.call(ByteBuddyInterceptor.java:45) ~[hibernate-core-7.4.15.Final.jar:7.4.15.Final]
   at org.hibernate.proxy.ProxyConfiguration$InterceptorDispatcher.intercept
   ```

   The error and stack frames are quoted from the available excerpt, which ends at the interceptor frame. The reliable fact: the lazy `SeatInventory` proxy was accessed outside an active session, consistent with `FetchType.LAZY` and `spring.jpa.open-in-view=false`. User subsequently said “yes working as expected i tested all scenarios, what will be our next step?” in that follow-up. Exact patch was not supplied in the visible context; do not claim a DTO mapping or fetch-join implementation was selected without checking source. `hibernate-core-7.4.15.Final` and the package `com.micro.booking_service.entity.SeatInventory` are directly present in the excerpt and may help locate current code.

3. **Idempotency issues:** user asked whether the same idempotency key may be used across different seats, requested code/exception handling and another test, asked for explanation and live examples of `handleExistingBooking`, and asked why another check is required after taking the pessimistic lock. Later user statement: “idempotency issue is solved now”. The explained reason for rechecking under lock is that state can change between an initial read and lock acquisition; same logical operation must not create a duplicate, mismatched reuse must not silently reserve another seat. Actual idempotency scoping, constraint, return code, method signature and same-key/different-seat behavior should be verified against repository/tests.

4. **Confirm/expiry semantics:** user asked whether confirm should return current or discrete status, explicitly whether EXPIRED should be returned past the hold deadline; asked when the HELD seat becomes free and requested automatic expiry scheduler. Earlier specification's 409 is an expected HTTP response, while `EXPIRED` is a domain status; the chosen actual API contract is not present here.

5. **Batch processing:** user asked what happens if one item of a batch fails, why fourth failure rolls back the first three, and whether earlier items can proceed. The existing HLD proposed each booking expiry in its own transaction so one failure need not roll back all prior committed items. Exact selected scheduler implementation/transaction propagation annotations are unavailable. Verify source.

### C.3 Later actual naming breadcrumbs and schema caution

Later context says the real service used package `com.micro.booking_service`, with `SeatInventory`, `Booking` and status/ownership fields described as `locked_by_user`, `held_until`, `user_id`, `idempotency_key`, `created_at`, `confirmed_at`; `Booking` references `SeatInventory` with ManyToOne. Later summaries mention status words `HELD`, `CONFIRMED`, `EXPIRED`, `SOLD` (SOLD may be the seat status rather than booking status). Do not replace these from the initial `held_by_user_id`, `hold_expires_at` examples or invent exact Java field names. Confirm by looking at entity annotations, enums and Flyway scripts. The index `uk_active_booking_seat` was observed in a later DB error; only the exact constraint violation is direct evidence, not all columns/indexes in the current state.

### C.4 User's ongoing documentation and collaboration requirements

On 14 December 2026, user requested a comprehensive final Word (.docx) at **project completion**, not now: chronologically and sectionwise document all implementation phases, questions and minor details; every problem, error, failed approach, reasoning, solutions and code; database states; relevant diagrams/flows; experiments and results. The user reaffirmed this in later follow-up. Keep a reliable implementation journal and distinguish actual confirmed outcomes from proposed code. Bulkhead was explicitly deferred on Dec 22 and should be revisited/reminded at project end; explicit Feign timeout tuning was also deferred. The current task is just Markdown context handover, so do not resume development or create a final Word report prematurely.

## 14. Handover instructions for Codex (read-only reconciliation first)

1. Read this file as project history and the user's learning goals, not as the current repo manifest.
2. Inspect actual repository modules, `pom.xml` files, application properties/YAML, Flyway migrations, entities, enums, controllers, repositories, service methods, clients, schedulers and test scripts.
3. Reconcile fields (`held_by_user_id` vs reported `locked_by_user`, `hold_expires_at` vs reported `held_until`), package names (`com.seatrush.booking` vs `com.micro.booking_service`), table/index names and endpoint paths; maintain actual working code conventions.
4. Verify the most recent implementation status with actual source and test logs. In particular, identify whether confirm/expiry share consistent pessimistic locking; whether multiple instances and idempotency are tested; whether Wallet failure/compensation, outbox, Kafka, Redis, Auth, User and Event are present; and what the actual circuit breaker config does. No need to repeat already verified phases merely because their historical milestone is older.
5. Continue only when the user requests the next change, in small steps. Explain theory, show code, test in Postman/concurrency harness, check DB rows and record the result. Keep intentionally unsafe experiments separate from normal operation, and do not remove production safety constraints just because the initial learning plan demonstrated a bug.
6. Respect explicit deferments (extra `chk_seat_hold`, optimistic lock for now, bulkhead, Feign timeout tuning). Do not introduce RabbitMQ, separate Payment Service, new APIs, new constraints or implementation phases without the user's approval merely because they appeared in a draft or question.
7. Preserve the final project documentation commitment; maintain evidence and exact identifiers as development continues.

## Source and completeness notes

- Source files: `SeatRush project specification.pdf` (10 pp.) and `SeatRush_Full_HLD_LLD_Design.docx` (28 pp.; generated blueprint in conversation), both dated 10 December 2026. The PDF was read for original stage/schema/API/test descriptions; the HLD's generated content is available in the original conversation, and its saved opening sections were checked. These document descriptions represent design intent, not repository state.
- Initial conversation: the user's revised project brief; setup screenshot; Compose and init SQL pasted by user; explicit database existence and project import confirmations; schema/JPA/repository proposals; questions and illustrative table states; constraint deferment; version removal decision; multi-instance plan. No complete repository snapshot or raw test-output file present.
- Appendix C: later context excerpts and summaries only; no complete later conversation transcripts. Exact details absent from the supplied context are identified as unknown, rather than reconstructed. No architecture decisions were added in this handover, no code implemented, no tests run.
