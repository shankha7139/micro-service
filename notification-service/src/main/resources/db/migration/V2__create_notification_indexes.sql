CREATE INDEX idx_notification_user_created
    ON notifications (user_id, created_at DESC);

CREATE INDEX idx_notification_booking
    ON notifications (booking_id);

CREATE INDEX idx_notification_pending
    ON notifications (created_at)
    WHERE status = 'PENDING';
