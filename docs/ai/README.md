# LucidX AI 云版集成

本目录记录 AI 可选服务的架构决策、能力对照、威胁模型和阶段验收证据。

## 当前交付范围

- `lucidx-services/lucidx-ai` 是独立的 Spring Boot 4.1.3 服务，默认由
  `LUCIDX_AI_ENABLED=false` 关闭。
- 阶段 0 依赖探针和阶段 1 的服务骨架已经落地，包含租户感知的供应商密钥保存、Agent
  草稿/发布、公开 Agent 元数据、AI 资源迁移、RBAC 资源种子、管理端入口、公开聊天路由
  和 SSE 解析器。
- 剩余阶段已补上模型 CRUD、TXT/Markdown RAG 入库和词项检索、MCP JSON-RPC HTTP 边界、
  Redis Stream 运行事件存储以及按 `Last-Event-ID` 恢复的 SSE 端点。真实模型调用、Tika
  复杂文档解析、嵌入和 Milvus 向量检索仍保持适配器边界。
- 密钥只保存 AES-256-GCM 密文，列表只返回脱敏后缀。公开聊天的完整运行时、RAG、MCP
  沙箱、SKILL、会话续传和长期记忆仍需后续阶段实现，服务不会用空实现伪装成已完成。

## 阶段 0 证据

| 检查 | 结果 |
| --- | --- |
| Spring AI 2.0.4 与 Boot 4.1.3 | 隔离 POM `dependency:tree` 成功 |
| Jackson 3 | `spring-ai-client-chat` 和 `spring-ai-mcp` 使用 `tools.jackson.*` |
| Jackson 2 风险 | OpenAI、Tika 和现有 JSON Schema 依赖会引入 `com.fasterxml.jackson.core`，首版不装入 AI 服务 |
| Milvus SDK | `io.milvus:milvus-sdk-java:3.0.15` 已纳入 BOM 探针并成功解析 |
| Milvus 容器 | 本机镜像仓库在拉取 `milvusdb/milvus:v2.6.12` 时连接重置，真实容器验收待镜像可用后重跑 |
| SSE | BFF 识别 `text/event-stream` 后不走 16 MiB 聚合，Gateway AI 路由可配置 600 秒总时限，Nginx 关闭缓冲并配置 600 秒读取时限 |

## 安全边界

SaaS 默认关闭宿主终端、文件写入和 stdio MCP。AI 公开路径只由 Gateway 代码白名单放行，
不能接受客户端租户头。供应商 URL 只接受无用户信息的 HTTPS 地址。后续 HTTP MCP、远程
模型导入和对象存储下载必须复用 SSRF 和路径校验组件，不能直接拼接 URL 或宿主路径。
