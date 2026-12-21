-- 先将所有消费者升级到按本机已配置渠道领取的版本。保留原约束语义并扩展两种投递渠道。
ALTER TABLE lx_notify_outbox
  DROP CONSTRAINT lx_notify_outbox_channel_check,
  DROP CONSTRAINT lx_notify_outbox_check,
  ADD CONSTRAINT ck_lx_notify_channel CHECK (channel IN ('IN_APP', 'SMTP', 'WEBHOOK', 'SMS', 'ARCHIVE')),
  ADD CONSTRAINT ck_lx_notify_address CHECK ((channel IN ('SMTP', 'SMS')) = (address IS NOT NULL));

ALTER TABLE lx_notify_receipt
  DROP CONSTRAINT lx_notify_receipt_channel_check,
  ADD CONSTRAINT ck_lx_receipt_channel CHECK (channel IN ('IN_APP', 'SMTP', 'WEBHOOK', 'SMS', 'ARCHIVE'));
