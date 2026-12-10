-- 1. Seat inventory
CREATE TABLE seat_inventory (
                                id UUID PRIMARY KEY,
                                event_id UUID NOT NULL,
                                seat_number VARCHAR(20) NOT NULL,

                                status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',

                                held_by_user_id UUID,
                                hold_expires_at TIMESTAMPTZ,

                                version BIGINT NOT NULL DEFAULT 0,

                                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                CONSTRAINT uk_event_seat
                                    UNIQUE (event_id, seat_number),

                                CONSTRAINT chk_seat_status
                                    CHECK (status IN ('AVAILABLE', 'HELD', 'SOLD'))
);

-- 2. Bookings
CREATE TABLE bookings (
                          id UUID PRIMARY KEY,

                          seat_id UUID NOT NULL,
                          user_id UUID NOT NULL,

                          status VARCHAR(30) NOT NULL,

                          idempotency_key VARCHAR(100),

                          created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          confirmed_at TIMESTAMPTZ,

                          CONSTRAINT fk_booking_seat
                              FOREIGN KEY (seat_id)
                                  REFERENCES seat_inventory(id),

                          CONSTRAINT chk_booking_status
                              CHECK (
                                  status IN (
                                             'HELD',
                                             'CONFIRMED',
                                             'EXPIRED',
                                             'CANCELLED',
                                             'PAYMENT_FAILED'
                                      )
                                  ),

                          CONSTRAINT uk_user_idempotency
                              UNIQUE (user_id, idempotency_key)
);

-- Only one active booking per seat
CREATE UNIQUE INDEX uk_active_booking_seat
    ON bookings(seat_id)
    WHERE status IN ('HELD', 'CONFIRMED');

-- Useful indexes
CREATE INDEX idx_seat_event_status
    ON seat_inventory(event_id, status);

CREATE INDEX idx_booking_user
    ON bookings(user_id);

CREATE INDEX idx_booking_expiry
    ON seat_inventory(hold_expires_at)
    WHERE status = 'HELD';
