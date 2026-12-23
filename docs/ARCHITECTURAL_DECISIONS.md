# Architectural decisions and rationale

- Booking owns live seat inventory and booking history; Event owns static layouts; Wallet owns balances and ledger. Cross-service UUIDs are references, not cross-database foreign keys.
- PostgreSQL is the shared concurrency authority. JVM-local ReentrantLock is educational and cannot coordinate multiple instances. Pessimistic locking was adopted; optimistic locking deferred. Preserve active booking uniqueness and idempotency safeguards; verify current schema.
- Seat HELD is a temporary reservation; Booking HELD is durable attempt history. SOLD corresponds to CONFIRMED. Expiry requires explicit state transitions, not just passage of time.
- Flyway owns schema; Hibernate validates. Keep persistence access within transaction boundaries; EntityGraph addresses fetching, not locking.
- Wallet calls use discovery and Feign, not Gateway. Do not hold database locks across network calls. Payment preparation, debit and finalization have separate transaction boundaries. Unknown payment outcomes must not be treated as definitive failures; preserve pending state until reconciled. Verify actual implementation against Phase 10.4 in history.
- Debit idempotency and ledger evidence are critical. Do not blindly refund or release an uncertain payment. Saga/reconciliation and outbox are planned, not verified complete.
- User identity is currently supplied for development; authenticated identity is planned. Do not treat development APIs as production secure.

Detailed rationale, alternatives and exact discussed code: [design blueprint](history/01_DESIGN_BLUEPRINT.md), [booking foundation](history/02_BOOKING_FOUNDATION.md), [later implementation](history/03_IMPLEMENTATION_AND_PAYMENT.md). These are conversation-derived decisions, not an audited repository inventory.
