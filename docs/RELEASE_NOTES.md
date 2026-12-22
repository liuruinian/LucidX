# LucidX 0.1.0-SNAPSHOT 本地验收说明

**发布状态为 No-Go**。本次是开发工作区快照。可用于隔离验证，不能作为客户上线授权、正式版本或服务承诺。
交付清单中 `commit` 为基线提交，工作区源码以 `sources.json` 和 `source.zip` 的摘要为准。

## 支持与改动

- PostgreSQL 16 + ROW，JDK 21、Spring Boot 4.1.3，Linux amd64 容器。其他数据库及物理隔离策略不在首版范围。
- 复核调度线程隔离、审计积压、权限查询和 BFF 会话读取。保留原始失败数据及两套尾延迟比较。
  测试池和压测机数据库参数只用于[隔离性能验证](../lucidx-deploy/perf/README.md)。
- 更新 Tomcat、Guava、Commons IO 和 Nacos 依赖装配。改用 Nacos 纯依赖客户端并显式管理依赖，
  禁用未使用的 Gateway JSON 到 gRPC 过滤器。站点自定义此类路由的，升级前须单独验证兼容性。
- Web 依赖升级到 Axios 1.22.0。锁文件中的开发依赖 glob 为 10.5.0。更新基础镜像及经过校验的 Alpine 运行包。
  保留中低危和待人工核对的许可证明细。扫描结论受扫描范围、工具版本和数据库日期限制。
- 增加本地八容器启动、外部托管依赖的 Compose 模板、Kubernetes 清单和发布检查、Nacos 快照、
  PostgreSQL 逻辑恢复以及离线交付包。旧版发布参数和未固定摘要的镜像引用需要按新手册调整。

## 升级前必读

1. 对照[部署手册](ops/README.md)准备同源入口、代理、证书、密钥文件和持久化。生产没有预置账号。
2. 对照 `source.json` 的迁移清单核实当前库。System 主迁移至 V15，扩展按约定单独启用。
   在 V10 环境到 V15 的[演练](BACKUP_RESTORE.md)中，应用回退不撤销数据库迁移。
3. 核对[安全配置](implementation/security.md)、[升级](UPGRADE.md)和[回退](ROLLBACK.md)中的会话与密钥窗口。
   如旧会话格式与新版本不兼容，安排用户保存工作并重新登录。
4. 验收记录见[实施索引](implementation/README.md)。真实客户、独立验收人、受保护远端环境、正式版本与签署授权均由独立审批流程确认。
