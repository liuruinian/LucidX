# AI 服务运行手册

## 启用

1. 设置 `LUCIDX_AI_ENABLED=true`、`LUCIDX_AI_SECRETS_MASTER_KEY`，密钥为 Base64 编码的
   32 字节值。
2. 配置 AI PostgreSQL 数据源、Nacos `lucidx-ai.yaml` 和 Gateway 服务发现。
3. 先执行健康检查，再授予 AI 资源权限。公开聊天和工具开关保持关闭，直到安全验收完成。

## OpenAI 兼容供应商

供应商 API Key 只通过运行时密钥或加密后的业务表提供。仓库不保存真实密钥。

TeleChat3 示例配置：

```text
baseUrl=https://openapi.teleagi.cn/aipaas/telechat3-438b-a24b
completionEndpoint={baseUrl}/v1/chat/completions
model=TeleChat3-438B-A24B
```

StepFun 示例配置：

```text
baseUrl=https://api.stepfun.com/v1
completionEndpoint={baseUrl}/chat/completions
model=<从 /v1/models 选择>
```

仓库提供 `LiveProviderCompatibilityTest`，只有设置以下环境变量后才会运行，避免测试日志
和制品携带密钥：

```text
LUCIDX_LIVE_PROVIDER_TEST=true
LUCIDX_TELEAGI_KEY=<runtime secret>
LUCIDX_STEPFUN_KEY=<runtime secret>
LUCIDX_STEPFUN_MODEL=<model id>
```

## 回退

先下架公开 Agent，等待当前 SSE/worker 终止，再关闭 Gateway AI 路由和 `LUCIDX_AI_ENABLED`。
保留 `flyway_history_ai`、AI 表和 Milvus collection，不执行 down migration 或数据库 clean。
回退核心服务时不要修改 V1～V23。

## 当前限制

当前阶段已经提供模型 CRUD、TXT/Markdown RAG 入库和词项检索、MCP JSON-RPC HTTP 边界、
Redis Stream 事件读写和 `Last-Event-ID` SSE 恢复。模型供应商真实调用、Tika 复杂文档解析、
嵌入和 Milvus 向量检索、consumer group worker、访客 token、工具循环和公开聊天 send/stop
仍需下一步接入。Milvus 镜像由于本机仓库连接重置没有完成真实容器验收。
