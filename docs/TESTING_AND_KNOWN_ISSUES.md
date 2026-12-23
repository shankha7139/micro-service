# Testing and known issues

Historical test evidence is preserved in all three handovers. No new tests were run during consolidation.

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


Earlier tests and failures: see [Booking foundation](history/02_BOOKING_FOUNDATION.md) sections 10–12 and [later implementation](history/03_IMPLEMENTATION_AND_PAYMENT.md) sections 4–7. Do not confuse illustrative outputs with observed results.
