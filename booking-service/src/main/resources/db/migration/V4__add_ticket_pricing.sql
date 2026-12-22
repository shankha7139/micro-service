ALTER TABLE seat_inventory
    ADD COLUMN price NUMERIC(19,2);

ALTER TABLE bookings
    ADD COLUMN amount NUMERIC(19,2);

-- Initialize existing seats for development
UPDATE seat_inventory
SET price = 800.00;

-- Initialize existing booking records
UPDATE bookings b
SET amount = s.price
    FROM seat_inventory s
WHERE b.seat_id = s.id;

ALTER TABLE seat_inventory
    ALTER COLUMN price SET NOT NULL;

ALTER TABLE bookings
    ALTER COLUMN amount SET NOT NULL;

ALTER TABLE seat_inventory
    ADD CONSTRAINT chk_seat_price
        CHECK (price > 0);

ALTER TABLE bookings
    ADD CONSTRAINT chk_booking_amount
        CHECK (amount > 0);
