ALTER TABLE bookings
DROP CONSTRAINT IF EXISTS chk_booking_status;

ALTER TABLE bookings
    ADD CONSTRAINT chk_booking_status
        CHECK (
            status IN (
                       'HELD',
                       'PAYMENT_PENDING',
                       'CONFIRMED',
                       'EXPIRED',
                       'CANCELLED',
                       'PAYMENT_FAILED'
                )
            );

DROP INDEX IF EXISTS uk_active_booking_seat;

CREATE UNIQUE INDEX uk_active_booking_seat
    ON bookings(seat_id)
    WHERE status IN (
    'HELD',
    'PAYMENT_PENDING',
    'CONFIRMED'
);