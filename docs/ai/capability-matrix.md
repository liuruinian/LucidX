# 云版能力对照矩阵

| 能力 | 当前状态 | 后续阶段 | 关键验收 |
| --- | --- | --- | --- |
| 供应商密钥 | 阶段 1 基础实现 | 阶段 1 | AES-GCM、脱敏、租户负向测试 |
| 模型 CRUD/连通性 | CRUD、OpenAI 兼容客户端已实现，TeleChat/StepFun 真实端点返回 200 | 阶段 1 | 供应商密钥入库、OpenAI 兼容契约、超时、SSRF |
| Agent 草稿/发布 | 阶段 1 基础实现 | 阶段 1 | 不可变修订、跨租户绑定 |
| RAG/Tika/Milvus | 未实现，依赖探针已记录 | 阶段 2 | 真实 PostgreSQL + Milvus |
| RAG 内容基础 | TXT/Markdown 分片、入库和词项检索已实现 | 阶段 2 | Tika、嵌入、Milvus、向量检索 |
| HTTP/stdio MCP | JSON-RPC HTTP 边界和出站 URL 策略已实现 | 阶段 3 | tools/list、schema、沙箱、取消 |
| SKILL ZIP | 路径防穿越策略已实现 | 阶段 3 | 符号链接、压缩炸弹、文件树 |
| Redis Stream 运行时 | 运行事件、任务 consumer group、ACK、stale claim、heartbeat、dead-letter 已实现 | 阶段 4 | outbox、真实模型执行、取消、重试回放 |
| SSE 代理/公开路由 | Redis Stream `Last-Event-ID` 恢复已实现 | 阶段 4 | 5 分钟真实链路、心跳、停止 |
| 长期记忆 | 表已建 | 阶段 4 | Agent × visitor 水位线、删除 |
| 配额与可观测性 | 配置和表骨架已建 | 阶段 5 | 低基数指标、成本、soak |
