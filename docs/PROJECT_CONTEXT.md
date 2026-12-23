# Project context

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

