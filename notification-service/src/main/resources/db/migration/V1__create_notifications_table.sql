CREATE TABLE notifications (

                               id UUID PRIMARY KEY,

                               event_id UUID NOT NULL,

                               booking_id UUID NOT NULL,

                               user_id UUID NOT NULL,

                               notification_type VARCHAR(30) NOT NULL,

                               channel VARCHAR(20) NOT NULL,

                               message TEXT NOT NULL,

                               status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                               retry_count INTEGER NOT NULL DEFAULT 0,

                               created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               sent_at TIMESTAMPTZ,

                               CONSTRAINT uk_notification_event
                                   UNIQUE (event_id),

                               CONSTRAINT chk_notification_status
                                   CHECK (status IN ('PENDING', 'SENT', 'FAILED')),

                               CONSTRAINT chk_notification_type
                                   CHECK (notification_type IN ('BOOKING_CONFIRMED')),

                               CONSTRAINT chk_notification_channel
                                   CHECK (channel IN ('EMAIL', 'SMS', 'IN_APP')),

                               CONSTRAINT chk_notification_retry_count
                                   CHECK (retry_count >= 0),

                               CONSTRAINT chk_notification_sent_at
                                   CHECK (
                                       (status = 'SENT' AND sent_at IS NOT NULL)
                                           OR
                                       (status <> 'SENT' AND sent_at IS NULL)
                                       )
);