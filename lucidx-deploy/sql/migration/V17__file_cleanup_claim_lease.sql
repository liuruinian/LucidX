-- 文件清理意图区分上传残留与显式删除，并用租约避免 worker 在远程 I/O 期间长期持锁。
ALTER TABLE lx_file_cleanup
  ADD COLUMN kind VARCHAR(8) NOT NULL DEFAULT 'DELETE',
  ADD COLUMN lease_until TIMESTAMPTZ,
  ADD COLUMN claim_token UUID;

ALTER TABLE lx_file_cleanup
  ADD CONSTRAINT ck_lx_file_cleanup_kind CHECK (kind IN ('UPLOAD', 'DELETE'));

COMMENT ON COLUMN lx_file_cleanup.kind IS 'UPLOAD=上传清理意图，DELETE=显式删除或失败补偿';
COMMENT ON COLUMN lx_file_cleanup.lease_until IS 'worker 领取租约；远程删除在此时间后可由其他 worker 接管';
COMMENT ON COLUMN lx_file_cleanup.claim_token IS '本次领取令牌；完成或重试时必须匹配，避免覆盖新补偿意图';
