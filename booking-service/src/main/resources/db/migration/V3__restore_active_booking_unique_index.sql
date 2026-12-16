CREATE UNIQUE INDEX IF NOT EXISTS uk_active_booking_seat
    ON bookings(seat_id)
    WHERE status IN ('HELD', 'CONFIRMED');