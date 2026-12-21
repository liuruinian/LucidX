-- 逐条领取到期绑定时按时间和 ID 扫描，避免每同步一个消费者都重新排序整张表。
CREATE INDEX idx_lx_api_key_due ON apisix_ak_custom_binds (last_sync_at NULLS FIRST, id);
