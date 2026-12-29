# ADR-0002 Spring AI 版本与向量存储

## 状态

已采用

## 决策

首版固定 Spring AI BOM 2.0.4，保持 LucidX Boot 4.1.3，不为 AI 单独升级平台。向量存储
目标为 Milvus 2.6+，AI 元数据和状态存 PostgreSQL，Redis 只负责队列、结果流和限流。

## 兼容性边界

Chat Client 和 MCP 依赖的隔离探针通过 Maven 解析并使用 Jackson 3。OpenAI 适配器、Tika
解析器和当前 JSON Schema 组件会带入 Jackson 2 核心，因此它们不能在没有依赖排除、替换或
批准例外的情况下加入首版运行时。Milvus SDK 3.0.15 已解析，Milvus 容器由于镜像仓库连接
重置没有完成真实启动验收。
