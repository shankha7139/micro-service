# Roadmap and deferred work

Current checkpoint: Phase 10.4.6; development paused. Read testing and known issues before resuming.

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
