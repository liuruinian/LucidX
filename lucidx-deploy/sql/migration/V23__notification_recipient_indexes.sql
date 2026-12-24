CREATE INDEX idx_notify_outbox_recipient_channel_state
  ON lx_notify_outbox (tenant_id, owner_user_id, channel, state);
CREATE INDEX idx_notify_receipt_recipient_channel_time
  ON lx_notify_receipt (tenant_id, owner_user_id, channel, delivered_at DESC);
