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
