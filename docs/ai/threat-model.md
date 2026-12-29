# AI 集成威胁模型

| 资产/入口 | 威胁 | 控制 | 验证 |
| --- | --- | --- | --- |
| 公开聊天 | IDOR、伪造租户、重放 | UUID + 签名访客令牌 + 对象归属校验 + 幂等键 | `PublicChatAuthorizationTest` |
| 供应商 URL/MCP URL | SSRF、DNS rebinding、重定向 | HTTPS、IP/端口白名单、逐跳校验、禁重定向 | 负向 SSRF 集成测试 |
| API Key、MCP headers/env | 密钥泄露 | AES-256-GCM、脱敏、日志过滤、轮换 | 密钥单测与日志扫描 |
| stdio/shell | RCE、沙箱逃逸 | SaaS 默认关闭，受控 worker、资源上限、审批 | 沙箱逃逸测试 |
| 文档/ZIP | Zip Slip、压缩炸弹、恶意解析 | 真实路径解析、符号链接拒绝、数量/大小/时长上限 | 归档安全测试 |
| 向量集合 | 跨租户检索 | 租户独立 collection 或强制过滤，删除联动 | 多租户负向测试 |
| SSE/Redis Stream | 丢事件、重复、资源耗尽 | outbox、consumer group、心跳、有限重试、取消清理 | 断线续传和故障注入 |
| 提示与工具 | 提示注入驱动写操作 | 工具白名单、最小权限、写操作审批、预算 | 工具调用安全测试 |
