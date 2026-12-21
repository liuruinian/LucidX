# 四服务本地负载验证

需要 Java 21 的 `jcmd`、Docker、PyYAML、[Grafana k6 官方 CLI](https://grafana.com/docs/k6/latest/set-up/install-k6/) 和已经构建的四个服务 JAR。在仓库根目录运行。也可通过 `--k6` 传入本地可执行文件。

```sh
python lucidx-deploy/perf/run_load.py rate
python lucidx-deploy/perf/run_load.py mixed --seconds 120 --vus 5
python lucidx-deploy/perf/run_load.py soak --seconds 1800 --vus 5
python lucidx-deploy/perf/run_load.py mixed --seconds 120 --vus 5 --baseline docs/implementation/benchmarks/pre-optimization.json
```

- 只向运行器新建的回环端口发请求。脚本在独立容器初始化数据，退出会清理容器和服务。禁止向已有数据库手工执行 `fixtures.sql`。JAR、脚本和数据摘要随结果保存，原始 JVM 线程栈和密码不会写入性能报告。
- `mixed` 每五个虚拟用户中四个访问大租户，一个访问低流量租户。每个用户首次及每 25 轮重新走带 CSRF 的 BFF 登录。每轮会话读取、角色分页、用户字段权限分页、深页审计，每四轮并发三次已审计导出并下载一份用户 CSV，检查租户内容。每轮停顿 150 ms。包含冷启动。
- `rate` 只修改隔离网关系统路由，补充速率 2、突发 3。18 个并发请求必须同时见到成功和 429，其他响应失败。该数据不能用来推断线上吞吐。
- `soak` 至少 1,800 秒，约 30 秒采样一次。必须无 OOM、无进程退出、无业务或 HTTP 错误率达到 0.1% 的情况。按预热后与末段中位数检查线程、连接、堆用量，暂定增长分别不超过 5 条线程、2 个连接和 128 MiB。这些是本地调查阈值，监测结果不能独立排除慢速泄漏。
- `--baseline` 检查相同脚本、数据与并发度下每类请求 p95、p99 的退化是否超过 10%。请在同类硬件、相同运行时间下标定多次。变更脚本后须重新采集对照。报告用 k6 [自定义汇总](https://grafana.com/docs/k6/latest/using-k6/k6-options/reference/)输出，在终端显示的 `.tmp/local-stack/<id>/report.json` 中查看。

## 性能与资源门禁

完整检查使用同一硬件、JDK 21、相同镜像、每服务 2 个可用处理器和 512 MiB 最大堆。避免同时运行构建、镜像扫描或其他压测。保留所有失败报告及 JAR、脚本和数据摘要。短跑定位退化，持续负载单独验证。各项 p95、p99 与对应基线分别比较，不能用整体均值掩盖单项超限。成功响应仍需通过租户和数据内容校验。

```sh
python lucidx-deploy/scripts/run_local_stack.py probes --redis single
python lucidx-deploy/scripts/run_local_stack.py probes --redis sentinel
python lucidx-deploy/scripts/run_local_stack.py probes --redis cluster
python lucidx-deploy/perf/verify_bff.py session
python lucidx-deploy/perf/verify_bff.py stream
python lucidx-deploy/perf/run_load.py mixed --seconds 120 --vus 5 --baseline docs/implementation/benchmarks/pre-optimization.json
python lucidx-deploy/perf/run_load.py soak --seconds 1800 --vus 5 --baseline docs/implementation/benchmarks/pre-optimization.json
```

- `probes` 对四个真实 JAR 执行授权码单次使用、OIDC 刷新与撤销、CSRF、方法权限、跨服务追踪、两路审计落库、Redis 暂停和恢复。Sentinel 只有一个哨兵和一个主节点，Cluster 只有一个承担全部槽的主节点。两种环境均验证发现和命令兼容性，不能证明多节点故障切换。
- `session` 完成一次登录后由 6 个并发客户端共享该测试会话。预热 900 次后读取 18,000 次。每次都校验租户。统计 Redis 操作增量，用 JFR 每 2 ms 采集执行栈，分别计数全部样本、Jackson 栈样本和同栈含会话服务的 Jackson 样本。最后一项衡量存储层 JSON 转换，HTTP 响应仍需序列化。采样比例只作 CPU 热点线索。临时录制仅开启 ExecutionSample，解析后删除。
- `stream` 仍通过真实登录、BFF、Gateway 和验签，单独将测试系统路由的目标换成回环文件源，以便控制长度和主动断连。仅本次将代理上限设为 128 MiB，校验 129 MiB 请求返回 502、首块后断开能停止上游，以及 6 个慢速读者各下载 112 MiB。检查每个字节、长度及文件名。至少采集 3 次内存快照，观测到的 BFF 堆不得超过 384 MiB，JVM direct buffer 指标不得超过 128 MiB。此指标不包含进程全部堆外开销，也不排除采样间峰值。
- `soak` 需要至少 1,800 秒及 50 个连续采样点，相邻样本间隔不超过 75 秒。除原有 `jcmd` 与 PG 检查外，用独立随机监控凭据抓取四个服务。对照预热后第二个四分之一窗口和排空前最后 10 点的中位数，检查 Redis 客户端数与 Hikari 连接数增量不超过 2、JVM 存活线程增量不超过 5、直接缓冲区增量不超过 64 MiB、审计队列增量不超过 50。持续等待连接、超过池预算、出现审计死信、OOM、服务退出、指标缺失或非有限值均失败。故障注入与正常浸泡测试必须分开。

## 资源配置

- System 使用 [Spring Boot 数据源自动装配](https://docs.spring.io/spring-boot/how-to/data-access.html)。`shared-db.yaml` 绑定 `DB_SCHEMA`、`DB_POOL_MAX`、`DB_POOL_MIN` 和以 `_MS` 结尾的连接、验证、空闲和生命周期超时。最大池默认 10，最小空闲默认 2。按 [HikariCP 参数](https://github.com/brettwooldridge/HikariCP) 设置，验证超时小于获取连接超时。启动时必须满足下式。容量取 [PostgreSQL 普通连接上限](https://www.postgresql.org/docs/16/runtime-config-connection.html)、数据库限额和角色限额中适用的最小值。普通上限扣除超级用户和保留角色预留。其他服务、备份及运维工具计入 `DB_OTHER_CONNECTIONS`。`DB_EXTRA_REPLICAS` 要覆盖滚动发布的临时副本以及仍在终止的旧实例。各个服务必须在部署前合并核算，同一数据库不会自动为不同服务分别留出预算。

```text
DB_POOL_MAX × (DB_MAX_REPLICAS + DB_EXTRA_REPLICAS) + DB_OTHER_CONNECTIONS ≤ 可用容量
```

- Redis 配置统一见 [shared-redis.yaml](../nacos/config/shared-redis.yaml)。切换拓扑要完整替换 `spring.data.redis.cluster` 段，保留 SSL、认证、池和超时。单机改为同级 `host` 和 `port`。哨兵改为 `sentinel.master`、`sentinel.nodes` 以及独立的哨兵凭据。数据节点使用父级认证，Cluster 数据库只能为 0。[Lettuce](https://docs.spring.io/spring-data/redis/reference/redis/drivers.html) 可复用原生连接，`REDIS_POOL_MAX` 约束池化连接，不能据此推断集群的 TCP 总数。默认客户端队列上限 1024，重连间隔 100 ms 至 5 s，断线拒绝命令，恢复连接不自动重放旧请求。客户端参数与拓扑变更须滚动重启。
- `application-common.yaml` 的 `lucidx.http` 默认连接超时 3 秒，普通响应读超时 5 秒，流式读空闲超时 30 秒。普通与流式调用的总时限分别为 15 秒和 120 秒。每个 WebClient 目标独立限制 64 个连接、32 个排队申请及 48 个在途请求，最长等候 500 ms。响应体完成、错误、取消时释放许可。默认 40 次调用窗口，至少 20 次调用且失败率达到 50% 时断开 15 秒。Feign 禁用传输及客户端自动重试，熔断后失败关闭。参见 [Reactor Netty HTTP](https://projectreactor.io/docs/netty/release/reference/http-client.html) 和 [OpenFeign](https://docs.spring.io/spring-cloud-openfeign/reference/spring-cloud-openfeign.html)。

## 日志、指标和审计告警

- `prod`、`production`、`cloud` 或 `json` 使用结构化日志。按 [AsyncAppender 语义](https://logback.qos.ch/manual/appenders.html) 使用 2048 条有界队列，队列满时阻塞，正常停机等待排空。进程强杀可能丢日志，关键审计另走 Redis Stream 或数据库事务发件箱。避免采集凭据、请求体、查询字符串及完整异常消息。
- [Prometheus 指标](https://docs.micrometer.io/micrometer/reference/implementations/prometheus.html) 默认关闭。显式注入 `LUCIDX_METRICS_ENABLED=true` 和至少 32 字符的独立随机 `LUCIDX_METRICS_TOKEN`，抓取器通过受控凭据文件传递 Bearer 认证。默认仅回环 `9400/metrics`，用 `LUCIDX_METRICS_PORT` 区分同机服务。独立监听器为 HTTP，使用容器内回环或受保护的私网加 TLS 代理。使用 `LUCIDX_METRICS_ADDRESS=0.0.0.0` 时必须先限制网络来源。业务入口禁止转发该路径，抓取账号不得复用内部 API 密钥。
- 监控 `hikaricp_connections_pending`、`jvm_threads_live_threads`、`lucidx_http_permits`、`lucidx_http_circuit_open`、`lucidx_gateway_admission_total`、`lucidx_bff_session_operations_total` 及 `lucidx_policy_hit_ratio`。自定义标签只允许固定操作、结果、来源或目标枚举。跟踪 ID、租户、用户、完整 URL 均不可作为时序标签。
- `lucidx_audit_dead > 0` 立即处理。`increase(lucidx_audit_errors_total[5m]) > 0`、队列连续增长、抓取失败或深度为 NaN 时检查 Redis、System 收据和认证链路。Auth、BFF 每来源一个 15 秒带所有权校验的租约，每批最多 50 条，只确认正向回执，默认失败 10 次转入死信。默认 50,000 条容量包含死信。禁止直接裁剪待投递队列。System 发件箱保留失败原因和隔离时间。每轮每个 System 实例先处理 50 条，只有满批才继续，最多 3 批。每批独立提交并以 `SKIP LOCKED` 避免多实例争抢。下一轮在完成后默认间隔 3 秒，实际容量随事务耗时和坏消息比例降低。
- 排除原因、核对事件摘要和收据后，由受限运维账号在对应 Redis 集群按单条 Stream ID 运行 [重放脚本](../../lucidx-starters/lucidx-audit-spring-boot-starter/src/main/resources/META-INF/lucidx/audit/replay.lua)。两个键依次为 `lx:{audit-AUTH}:pending`、`lx:{audit-AUTH}:pending:dead`，BFF 将两处 AUTH 同时改成 BFF。唯一参数是死信流条目 ID。返回 1 只表示已原子移回待投递队列，必须继续检查数据库收据、正文和队列深度。返回 0 表示该条目已不存在。摘要冲突、畸形载荷需先隔离调查，不能盲目循环重放。
