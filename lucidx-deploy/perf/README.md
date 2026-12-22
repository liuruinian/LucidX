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

## 隔离网络双基线

Windows 到 Docker Desktop 的转发路径和同机 Linux 内的延迟应分别报告。用本机 Docker 的 Linux 容器做配对实验。预先缓存 `postgres:16-alpine`、`redis:7.4-alpine`、`eclipse-temurin:21.0.10_7-jdk` 和 `grafana/k6:2.4.0`，准备 JDK 21、Git 完整历史、Maven Wrapper、Python 3.11+、PyYAML 和四个当前服务的已构建包。以下 PowerShell 命令从根目录运行。

```powershell
$control = "73be167ba91a566e4351e048ff4f6ae9a8405bd2"
$location = ".tmp/compare-s0"
if (Test-Path -LiteralPath $location) { throw "请保留旧证据，使用空白副本进行归档构建" }
New-Item -ItemType Directory -Path $location | Out-Null
git archive --format=zip --output=.tmp/s0-source.zip $control
if ($LASTEXITCODE) { throw "缺少固定提交" }
python -m zipfile -e .tmp/s0-source.zip $location
if ($LASTEXITCODE) { throw "源码解包失败" }
.\mvnw.cmd -B -ntp -T 4 -f .tmp/compare-s0/pom.xml -Punit-tests clean package
if ($LASTEXITCODE) { throw "旧版构建失败" }
python -u lucidx-deploy/perf/run_colocated.py reference
```

保留输出中的 `Evidence` 文件，传给当前版运行器。例如，先将旧版结果的完整路径赋给 `$reference`，然后依次执行以下命令。

```powershell
python -u lucidx-deploy/perf/run_colocated.py mixed --paired "$reference"
python -u lucidx-deploy/perf/run_colocated.py rate
python -u lucidx-deploy/perf/run_colocated.py soak --paired "$reference" --seconds 1800
```

脚本核对旧版主源码、POM 与配置 Git 对象，分别记录重建 JAR 和当前 JAR 的 SHA-256。新建 PostgreSQL 容器使用 `--network none`，Redis、服务和 k6 仅共享它的回环网络。无宿主机映射、无外部业务地址、无项目目录挂载。仅在本机独占的 Docker 引擎运行，临时口令通过容器环境注入，能访问引擎的人仍有读取权限。退出后按创建的容器 ID 逐个清理临时卷和容器。

七类请求的 p95、p99 逐一对比[原始报告](../../docs/implementation/benchmarks/pre-optimization.json)与同网络旧版。两组 14 项均须不超过各自的 110%。旧版没有私有指标和审计收据，只作对照。当前版仍校验业务与 HTTP 错误率、数据库收据、来源确认数和排空窗口，持续压测另做所有资源检查。跨运行时结果保留环境差异，不推断生产吞吐或已消除原 Windows 路径的抖动。

可对 `mixed`、`rate` 和 `soak` 同时指定 `--pool 18`，单独核实 15 个并发导出与后台任务共同占用数据库时的容量上限。原始应用和旧版对照使用 10。持续负载、短负载、限流必须使用同一组 JAR、配置、镜像和池容量。对照与当前版均从 PostgreSQL 回读 `fsync`、`synchronous_commit`、`wal_sync_method`。前两项必须打开，最后一项必须一致。

`--group-commit` 用于本机验证 `commit_delay=372` 微秒、`commit_siblings=1`，数值源于本机临时卷的独立测量。必须同时传给对照、短测、限流和长测，配置不同的报告禁止配对。默认仍然为 0 和 5，生产部署不要直接照抄。`--wal-sync-method` 同理，默认 `fdatasync`。

`check_performance.py` 用 `--reference`、`--mixed`、`--rate`、`--soak`、`--control`、`--session`、`--stream` 分别接收同网旧版、当前版三个负载报告、阶段 4 会话对照、当前版会话与流式实测的原始 JSON。脚本复查样本、收据、摘要、错误率、响应大小和取消。项目将“明显下降”量化为相同采样脚本下每秒 SET 加 HSET 次数和会话 JSON 执行样本占比均至少减半。旧版控制组必须有正值。仅保留小规模预热或缺少观测的报告无法通过。

## 停压后审计对账

`mixed` 和 `soak` 使用同一份 `platform.js` 和 `fixtures.sql`。最后一次资源采样结束后才开始独立的对账窗口，最多等待 30 秒。此窗口不参与 p95、p99 或资源增长计算。`report.json` 中的 `httpFailureRate` 单列 HTTP 失败率，`auditDrain` 只记录统计值。

- 排除注入的 5 万条 `bench.history` 和 `bench.burst` 历史数据，按事件 ID 核对正文、收据、来源和租户。重复、孤立记录和残留发件箱均阻断验收。
- 分别将成功的 Auth 凭证校验、BFF 登录数与 k6 登录次数比较。System 审计导出和用户导出分别与 `audit_burst`、`export` 比较。任一计数不一致均失败。
- 三个来源的已确认条数须各自与数据库一致，待处理、死信和投递错误归零。长测仍按原窗口对比审计积压，不能用停压后的排空结果替代。只有本机独立测试库可以使用这套精确计数，外部流量会破坏计数前提。

## 租户 SQL 解析与隔离

内置 ROW 处理器在豁免标记之后、数据权限和分页之前执行。每个拦截器实例至多复用 256 个简单单表 SELECT 模板，最长复用 15 分钟。仅考虑长度不超过 4096 的受限字符集，拒绝数字、引号、注释、布尔字面量和保留占位串。自定义租户处理器、表别名、联表、子查询、写入和不能唯一定位条件的语句仍走原始 MyBatis-Plus 路径。

模板由原解析器生成括号和条件位置，仅保留表名和不含实际租户的文本。每次执行重新判断当前语句豁免、平台视图和表白名单并从调用方上下文生成表达式。没有有效租户且未获豁免时拒绝请求。不要在模板中保存租户 ID、参数值、权限判定或可变语法树。升级 MyBatis-Plus 前复跑 `TenantSelectPlanTest`、`DemoOrderTenantIsolationTest`、`DataScopeIntegrationTest`，检查等价输出、过期、并发与顺序。

## 资源配置

- System 使用 [Spring Boot 数据源自动装配](https://docs.spring.io/spring-boot/how-to/data-access.html)。`shared-db.yaml` 绑定 `DB_SCHEMA`、`DB_POOL_MAX`、`DB_POOL_MIN` 和以 `_MS` 结尾的连接、验证、空闲和生命周期超时。最大池默认 10，最小空闲默认 2。按 [HikariCP 参数](https://github.com/brettwooldridge/HikariCP) 设置，验证超时小于获取连接超时。启动时必须满足下式。容量取 [PostgreSQL 普通连接上限](https://www.postgresql.org/docs/16/runtime-config-connection.html)、数据库限额和角色限额中适用的最小值。普通上限扣除超级用户和保留角色预留。其他服务、备份及运维工具计入 `DB_OTHER_CONNECTIONS`。`DB_EXTRA_REPLICAS` 要覆盖滚动发布的临时副本以及仍在终止的旧实例。各个服务必须在部署前合并核算，同一数据库不会自动为不同服务分别留出预算。

```text
DB_POOL_MAX × (DB_MAX_REPLICAS + DB_EXTRA_REPLICAS) + DB_OTHER_CONNECTIONS ≤ 可用容量
```

- Redis 配置统一见 [shared-redis.yaml](../nacos/config/shared-redis.yaml)。切换拓扑要完整替换 `spring.data.redis.cluster` 段，保留 SSL、认证、池和超时。单机改为同级 `host` 和 `port`。哨兵改为 `sentinel.master`、`sentinel.nodes` 以及独立的哨兵凭据。数据节点使用父级认证，Cluster 数据库只能为 0。[Lettuce](https://docs.spring.io/spring-data/redis/reference/redis/drivers.html) 可复用原生连接，`REDIS_POOL_MAX` 约束池化连接，不能据此推断集群的 TCP 总数。默认客户端队列上限 1024，重连间隔 100 ms 至 5 s，断线拒绝命令，恢复连接不自动重放旧请求。客户端参数与拓扑变更须滚动重启。
- `application-common.yaml` 的 `lucidx.http` 默认连接超时 3 秒，普通响应读超时 5 秒，流式读空闲超时 30 秒。普通与流式调用的总时限分别为 15 秒和 120 秒。每个 WebClient 目标独立限制 64 个连接、32 个排队申请及 48 个在途请求，最长等候 500 ms。响应体完成、错误、取消时释放许可。默认 40 次调用窗口，至少 20 次调用且失败率达到 50% 时断开 15 秒。Feign 禁用传输及客户端自动重试，熔断后失败关闭。参见 [Reactor Netty HTTP](https://projectreactor.io/docs/netty/release/reference/http-client.html) 和 [OpenFeign](https://docs.spring.io/spring-cloud-openfeign/reference/spring-cloud-openfeign.html)。

## 连接复用和代理会话

- System 的 [Tomcat HTTP/1.1 连接](https://tomcat.apache.org/tomcat-11.0-doc/config/http.html)限定每条最多 5,000 次请求、空闲 30 秒。Gateway 连接池空闲 20 秒、寿命 5 分钟，仍受获取、建连、读取及总体超时约束。按 [Spring Boot 配置说明](https://docs.spring.io/spring-boot/appendix/application-properties/index.html)使用 `server.tomcat.max-keep-alive-requests` 与 `server.tomcat.keep-alive-timeout`，避免无界连接。修改时同步核对代理和服务端的超时次序。
- 排查频繁建连时，隔离环境可临时用 [Tomcat 访问日志格式](https://tomcat.apache.org/tomcat-11.0-doc/config/valve.html) `%{remote}p %D %s %X` 统计来源端口、耗时、状态和完成后连接状态。只保留聚合计数。端口可能复用，一个端口在一次测试中可以承载多条连接。勿记录请求头、查询串、Cookie 或正文。
- BFF 代理的 `BEARER` 读取使用同一个会话脚本。验证 ID、轮换别名、空闲与绝对期限、访问令牌、身份字段和角色权限列存在性，返回访问令牌及转发需要的字段。角色与权限列表不经过代理读取，令牌中的声明仍由下游校验。浏览器会话读取 `PROFILE` 不取令牌。非安全方法先校验来源和 CSRF，再决定是否刷新。需要刷新时持租约加载 `FULL` 并核对当前会话、租户和用户。
- 升级时保留 v2 的 Hash 字段、键和集群槽。旧实例的脚本与新脚本按各自 SHA 调用，不需要删除会话或清空脚本缓存。禁止仅凭本地缓存接受已撤销会话，禁止对授权码、刷新或导出失败进行透明重试。

## 日志、指标和审计告警

- `prod`、`production`、`cloud` 或 `json` 使用结构化日志。按 [AsyncAppender 语义](https://logback.qos.ch/manual/appenders.html) 使用 2048 条有界队列，队列满时阻塞，正常停机等待排空。进程强杀可能丢日志，关键审计另走 Redis Stream 或数据库事务发件箱。避免采集凭据、请求体、查询字符串及完整异常消息。
- [Prometheus 指标](https://docs.micrometer.io/micrometer/reference/implementations/prometheus.html) 默认关闭。显式注入 `LUCIDX_METRICS_ENABLED=true` 和至少 32 字符的独立随机 `LUCIDX_METRICS_TOKEN`，抓取器通过受控凭据文件传递 Bearer 认证。默认仅回环 `9400/metrics`，用 `LUCIDX_METRICS_PORT` 区分同机服务。独立监听器为 HTTP，使用容器内回环或受保护的私网加 TLS 代理。使用 `LUCIDX_METRICS_ADDRESS=0.0.0.0` 时必须先限制网络来源。业务入口禁止转发该路径，抓取账号不得复用内部 API 密钥。
- 监控 `hikaricp_connections_pending`、`jvm_threads_live_threads`、`lucidx_http_permits`、`lucidx_http_circuit_open`、`lucidx_gateway_admission_total`、`lucidx_bff_session_operations_total` 及 `lucidx_policy_hit_ratio`。自定义标签只允许固定操作、结果、来源或目标枚举。跟踪 ID、租户、用户、完整 URL 均不可作为时序标签。
- `lucidx_audit_dead > 0` 立即处理。`increase(lucidx_audit_errors_total[5m]) > 0`、队列连续增长、抓取失败或深度为 NaN 时检查 Redis、System 收据和认证链路。Auth、BFF 每来源一个 15 秒带所有权校验的租约，每批最多 50 条，只确认正向回执，默认失败 10 次转入死信。默认 50,000 条容量包含死信。禁止直接裁剪待投递队列。System 发件箱保留失败原因和隔离时间。每轮每个 System 实例先处理 50 条，只有满批才继续，最多 3 批。每批独立提交并以 `SKIP LOCKED` 避免多实例争抢。下一轮在完成后默认间隔 3 秒，实际容量随事务耗时和坏消息比例降低。
- 排除原因、核对事件摘要和收据后，由受限运维账号在对应 Redis 集群按单条 Stream ID 运行 [重放脚本](../../lucidx-starters/lucidx-audit-spring-boot-starter/src/main/resources/META-INF/lucidx/audit/replay.lua)。两个键依次为 `lx:{audit-AUTH}:pending`、`lx:{audit-AUTH}:pending:dead`，BFF 将两处 AUTH 同时改成 BFF。唯一参数是死信流条目 ID。返回 1 只表示已原子移回待投递队列，必须继续检查数据库收据、正文和队列深度。返回 0 表示该条目已不存在。摘要冲突、畸形载荷需先隔离调查，不能盲目循环重放。
