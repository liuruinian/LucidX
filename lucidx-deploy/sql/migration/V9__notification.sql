-- 发件记录、投递回执和用户已读状态分开。回执表示渠道接受，不代表用户已读。
CREATE TABLE lx_notify_outbox (
  tenant_id BIGINT NOT NULL CHECK (tenant_id > 0),
  owner_user_id BIGINT NOT NULL CHECK (owner_user_id > 0),
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  delivery_id UUID NOT NULL,
  channel VARCHAR(16) NOT NULL CHECK (channel IN ('IN_APP', 'SMTP', 'WEBHOOK')),
  recipient_id BIGINT NOT NULL CHECK (recipient_id > 0),
  address VARCHAR(254),
  subject VARCHAR(160) NOT NULL,
  body VARCHAR(4000) NOT NULL,
  state VARCHAR(16) NOT NULL DEFAULT 'READY' CHECK (state IN ('READY', 'SENDING', 'DELIVERED', 'DEAD')),
  attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
  available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  lease_id UUID,
  failure_code VARCHAR(64),
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (tenant_id, delivery_id),
  CHECK ((channel = 'SMTP') = (address IS NOT NULL)),
  CHECK ((state = 'SENDING') = (lease_id IS NOT NULL))
);

CREATE INDEX idx_notify_outbox_due ON lx_notify_outbox (state, available_at, tenant_id, delivery_id);
CREATE INDEX idx_notify_outbox_tenant ON lx_notify_outbox (tenant_id, state, created_at DESC);

CREATE TABLE lx_notify_receipt (
  tenant_id BIGINT NOT NULL CHECK (tenant_id > 0),
  owner_user_id BIGINT NOT NULL CHECK (owner_user_id > 0),
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  delivery_id UUID NOT NULL,
  channel VARCHAR(16) NOT NULL CHECK (channel IN ('IN_APP', 'SMTP', 'WEBHOOK')),
  delivered_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (tenant_id, delivery_id)
);

CREATE TABLE lx_notify_inbox (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL CHECK (tenant_id > 0),
  owner_user_id BIGINT NOT NULL CHECK (owner_user_id > 0),
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  delivery_id UUID NOT NULL,
  subject VARCHAR(160) NOT NULL,
  body VARCHAR(4000) NOT NULL,
  read_at TIMESTAMPTZ,
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (tenant_id, delivery_id)
);

CREATE INDEX idx_notify_inbox_recipient ON lx_notify_inbox (tenant_id, owner_user_id, id DESC);
