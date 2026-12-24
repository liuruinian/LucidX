ALTER TABLE lx_notify_outbox
  ADD COLUMN notification_type VARCHAR(32) NOT NULL DEFAULT 'SYSTEM'
    CHECK (notification_type ~ '^[A-Z][A-Z0-9_]{0,31}$');

ALTER TABLE lx_notify_inbox
  ADD COLUMN notification_type VARCHAR(32) NOT NULL DEFAULT 'SYSTEM'
    CHECK (notification_type ~ '^[A-Z][A-Z0-9_]{0,31}$');

CREATE TABLE lx_notify_preference (
  tenant_id         BIGINT      NOT NULL CHECK (tenant_id > 0),
  owner_user_id     BIGINT      NOT NULL CHECK (owner_user_id > 0),
  channel           VARCHAR(16) NOT NULL CHECK (channel IN ('IN_APP', 'SMTP', 'WEBHOOK')),
  notification_type VARCHAR(32) NOT NULL CHECK (notification_type ~ '^[A-Z][A-Z0-9_]{0,31}$'),
  enabled           BOOLEAN     NOT NULL,
  created_by        VARCHAR(64) NOT NULL,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_by        VARCHAR(64) NOT NULL,
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (tenant_id, owner_user_id, channel, notification_type)
);

CREATE INDEX idx_notify_inbox_recipient_type
  ON lx_notify_inbox (tenant_id, owner_user_id, notification_type, id DESC);
CREATE INDEX idx_notify_inbox_recipient_unread
  ON lx_notify_inbox (tenant_id, owner_user_id, id DESC) WHERE read_at IS NULL;

COMMENT ON COLUMN lx_notify_inbox.notification_type IS '通知业务类型，用于用户筛选与偏好';
COMMENT ON TABLE lx_notify_preference IS '用户按渠道和通知类型设置的投递偏好';
