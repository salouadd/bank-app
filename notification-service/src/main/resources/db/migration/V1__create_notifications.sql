CREATE TABLE notifications (
                               id          UUID PRIMARY KEY,
                               user_id     VARCHAR(64)  NOT NULL,
                               channel     VARCHAR(16)  NOT NULL,
                               content     TEXT         NOT NULL,
                               status      VARCHAR(16)  NOT NULL,
                               created_at  TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE INDEX idx_notifications_user_id ON notifications (user_id);
CREATE INDEX idx_notifications_status  ON notifications (status);