# 备份、恢复与演练

备份负责人保管快照和恢复说明，独立复核人保管可信摘要及取用记录。恢复前登记目标、租户范围、最后一致时刻、
不可恢复的数据范围和批准人。严禁把客户备份、身份凭据、JWK 私钥、含业务数据的日志或配置归档存入源码包。

## 恢复目标

本地演练的 RPO 是从停止写入到备份点零差异，以全表和序列一致为准。
RTO 从开始准备全新目标到恢复后首次完成浏览器业务校验，单列备份和下载时间。
以下为站点规划起点，需按容量和合同确认。不能从本地样本推算生产 SLA。

| 范围 | 建议 RPO | 建议 RTO | 保障与验证 |
| --- | --- | --- | --- |
| PostgreSQL 业务库 | 15 分钟 | 2 小时 | 每日全量、连续归档 WAL、告警并按月异机做时间点恢复。仅有夜间逻辑备份时最大丢失窗口约为备份间隔 |
| Nacos 配置 | 每次批准变更前后各留一份 | 30 分钟 | 记录命名空间、组、版本、七项摘要和生效时间。禁止并发写入 |
| Redis 会话及审计投递 | 审计已确认事件逐条对账，会话允许重登 | 30 分钟 | 验证持久化、复制、重放和撤销状态。缺失事件必须补偿并人工复核 |
| 文件与对象存储 | 与数据库引用点一致 | 2 小时 | 启用独立版本、跨故障域副本和完整性校验。核对引用、大小和访问边界 |

逻辑导出不包含 WAL、全局角色、站点授权、对象内容、外部密钥或 Redis。需要时间点恢复时使用经验证的数据库原生备份体系。
站点为每份备份设置加密、独立故障域、保留期限、最小权限和销毁记录。定期演练应覆盖最大租户、真实数据量级的合成数据和密钥轮换。

## PostgreSQL 16

使用匹配的 PostgreSQL 客户端和已审查的 libpq 服务文件。通过 `PGSERVICEFILE`、`PGPASSFILE` 指定受保护文件。
源配置只读，目标配置限于全新恢复实例，恢复账号需要在该实例创建数据库的权限。外部连接启用证书与主机名检查。
以下变量只承载服务别名、路径、数据库名和从可信台账取得的摘要。按站点替换，禁用 shell 调试回显。

```sh
python lucidx-deploy/scripts/pg_archive.py backup --service "$SOURCE_PROFILE" --database "$SOURCE_DB" \
  --archive "$NEW_DUMP"
python lucidx-deploy/scripts/pg_archive.py restore --service "$RECOVERY_PROFILE" --database "$NEW_DB" \
  --archive "$TRUSTED_DUMP" --sha256 "$TRUSTED_SHA256"
```

- 导出使用独占创建、custom 格式、15 秒锁等待和默认每个命令 3,600 秒上限。可经批准设置 `--timeout`。
  失败的零长度文件不可用。把输出的 SHA-256 和备份时刻登记在独立的可信台账。
- 仅恢复可信来源。即使摘要匹配也要先复核备份来源与扩展。
  恢复前检查格式、完整摘要和 `pg_restore --list`，只向新建的 UTF-8 库执行单事务恢复。
  目标同名时停止。恢复失败可能留下空库，标记隔离后调查，不自动清库或重试覆盖。
- 另行按批准脚本恢复角色、授权、扩展和行级隔离约束。检查 Flyway 历史、记录数、序列、
  租户与权限、文件引用、审计收据与业务摘要。先做只读校验，再用合成账号走读写闭环，确认不会触达真实外部通道。

## Nacos

按[配置操作说明](ops/README.md#nacos-配置)取得发布锁和授权。受控目录全程限制访问，
每个输出用新路径。以下 Bash 示例中 `SCOPE` 数组仅含站点标识。

```bash
SCOPE=(--origin "$NACOS_ADMIN_ORIGIN" --namespace "$NACOS_CONFIG_NAMESPACE" --group "$NACOS_GROUP")
python lucidx-deploy/scripts/ops_nacos.py export "${SCOPE[@]}" --snapshot "$NEW_SNAPSHOT"
python lucidx-deploy/scripts/ops_nacos.py verify "${SCOPE[@]}" --snapshot "$NEW_SNAPSHOT"
```

恢复前从独立台账核对文件摘要和站点范围。已存在完整七项的目标先保存恢复前状态。

```bash
python lucidx-deploy/scripts/ops_nacos.py import "${SCOPE[@]}" --snapshot "$TRUSTED_SNAPSHOT" --before "$PRE_RESTORE"
python lucidx-deploy/scripts/ops_nacos.py verify "${SCOPE[@]}" --snapshot "$TRUSTED_SNAPSHOT"
```

空组只允许用经审批的七份原始模板执行 `bootstrap --config-dir`，再按相同命名空间和组用原快照核验。
部分缺失时先隔离并核查原因，不得猜测默认值。核验配置实际生效和每个实例的版本后才释放发布锁。

## 本机端到端演练

新版本用已验证的五个本机镜像，旧版本仅提供对应 V10 的 System。内部开发仓库的历史基线为
`b28927c2b10ff94ca123435854484f03d0bd5194`。可在临时目录用 `git archive` 导出该版本，
按该版父 POM、BOM 和 System 依赖图独立构建，再用当前服务 Dockerfile、已校验的补丁和单独标签封装。
旧版只能用于隔离的兼容性验证，不得加入新交付包。外部接收方使用其受信的上一兼容版镜像。
以下脚本专门断言 V10 和 V15，其他版本须先制定对应验收断言。

```sh
python -u lucidx-deploy/scripts/rehearse_recovery.py --tag "$NEW_TAG" \
  --legacy-system-tag "$LEGACY_TAG" --report "$NEW_REPORT"
```

脚本在新建的源项目完成配置切换与回读、V10 到 V15、旧应用回退及再次升级。
停写后验证 Redis AOF、导出并记录数据库指纹，回收源项目和卷。
独立目标恢复配置和数据库，核对表内容、序列、拒绝覆盖和登录，退出后仅保留脱敏报告。
该流程不执行跨区域切换。实际切换需再次确认隔离、最后同步点、写入唯一性、缓存与会话处置、流量切换和回切计划。
