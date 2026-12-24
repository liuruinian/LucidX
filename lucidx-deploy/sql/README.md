# SQL 目录说明

本目录是 LucidX 数据库脚本的唯一事实源。`lucidx-system` 构建时会把 `migration/` 与 `seed/` 下的脚本汇总复制到 `classpath:db/migration`，由 Flyway 在服务启动时执行；`dev/` 不参与打包。

## 目录结构

```text
sql/
├── README.md
├── migration/                  # Flyway 版本迁移（按顺序执行，只追加不修改）
│   ├── V1__baseline.sql        # 最终单基线：12 张表一次建齐（原 V1~V6 已合并舍弃）
│   ├── V2__product_package.sql # 共享库 SaaS：产品包/套餐资源双表 + 租户联系人/域名/package_id
│   ├── V3__organization.sql    # 组织、部门、岗位及用户归属五表；存量用户保持未归属
│   ├── V4__role_data_scope.sql # DEPT_TREE 与 CUSTOM 组织/部门集合；同租户复合外键
│   ├── V5__audit.sql           # 审计 outbox、去重凭证与事件表
│   ├── V6__oidc_binding.sql    # 按租户绑定企业 OIDC 身份
│   ├── V7__tenant_provisioning.sql
│   ├── V8__file_object.sql
│   ├── V9__notification.sql
│   ├── V10__demo_asset.sql
│   ├── V11__policy_revision.sql
│   ├── V12__audit_delivery.sql
│   ├── V13__audit_monthly_maintenance.sql
│   ├── V14__api_key_reconciliation.sql
│   ├── V15__api_key_delivery.sql
│   ├── V16__user_session_resource_revision.sql
│   ├── V17__file_cleanup_claim_lease.sql
│   ├── V18__api_key_secret_revision.sql
│   ├── V19__audit_archive_chain.sql
│   ├── V20__notification_center.sql
│   ├── V21__apikey_secret_revision_history.sql
│   ├── V22__developer_portal_replay.sql
│   ├── V23__notification_recipient_indexes.sql
│   └── workflow/、report/、rule/、integration/  # 可选模块的独立版本段
├── seed/                       # Flyway 可重复种子（校验和变化时重跑，必须幂等）
│   ├── R__tenant_seed.sql      # 平台租户（id=1, platform, PLATFORM）
│   ├── R__dict_seed.sql
│   ├── R__resource_seed.sql
│   ├── R__organization_resource_seed.sql # A1 菜单/按钮/API；平台管理员补权幂等
│   ├── R__data_scope_resource_seed.sql # A2 角色目录 API；只显式补权平台管理员
│   ├── R__field_permission_resource_seed.sql # A3 字段能力与用户导出；企业显式授权
│   ├── R__audit_resource_seed.sql # A4 审计菜单/按钮/API，仅平台管理员显式补权
│   ├── R__saas_resource_seed.sql
│   ├── R__demo_asset_resource_seed.sql
│   └── workflow/、report/、rule/、integration/
└── dev/                        # 开发/演示环境手工脚本，不打包进 Flyway
    └── seed-platform-admin.sql
```

## 约定

- **migration/**：文件名 `V{序号}__{说明}.sql`。`V1__baseline.sql` 是最终结构（统一资源树、字典双表、API-Key/APISIX 三表，物理删除、不含 `del_flag`，唯一索引为普通唯一索引）；`V2__product_package.sql` 在此基础上追加产品包、套餐资源闭包与租户联系人/域名/`package_id` 字段。已部署的版本脚本禁止修改内容，后续变更一律追加新版本，避免 Flyway 校验和失败。
- **seed/**：文件名 `R__{说明}.sql`。必须可重复执行，所有写入使用 `ON CONFLICT DO NOTHING` 或先查后写；内容变化会触发 Flyway 重跑。`R__tenant_seed.sql` 固定初始化平台租户（`id=1`、`tenant_code=platform`、`tenant_type=PLATFORM`），登录与平台管理员依赖该行；普通企业租户按需创建。
- **dev/**：仅用于本机开发、演示或排障的引导脚本，不进入 `classpath:db/migration`；不要放生产必需的变更。
- 需要新增全局表时，同时更新 `lucidx-system/src/main/resources/application.yaml` 的 `lucidx.tenant.ignore-tables` 与 `SystemBootstrapConfigTest`。
- 表结构使用物理删除，不再使用逻辑删除列。
- **A1 组织目录**：V3 的五张表都有 `tenant_id`，不加入 `ignore-tables`；DO 不显式声明租户字段，关系写入由拦截器补充。复合外键拒绝跨租户绑定，用户删除级联清理归属；组织/部门/岗位被引用时阻断删除。主部门条件唯一索引属于业务约束，不是逻辑删除索引。
- **A1 资源种子**：独立脚本新增 3 个菜单、10 个按钮和 20 条 API；不自动扩展企业套餐或企业角色。仅既有平台管理员实际新增授权时递增会话版本，重复执行不递增。
- **A2 数据范围**：V4 的两张关系表都有 `tenant_id`，不加入忽略清单；复合外键阻止跨租户指定角色、组织或部门。角色物理删除级联清理 CUSTOM 范围，组织/部门被范围引用时拒绝删除。CUSTOM 不保存 SQL，不自动展开部门子树。
- **A2 资源种子**：新增 `1827`（`GET /system/role/scope-options`，`system:role:list`），资源总数为 1 DIR + 10 MENU + 37 BUTTON + 91 API。存量企业权限池和角色需显式授权，原迁移与种子不被改写。
- **A3 字段能力**：新增 `1206~1211` 邮箱/手机号脱敏、原文与修改能力，缺省隐藏且不可写；字段能力是 `BUTTON` 类型的受控权限，不代表独立路由。只有 `UserFields` 注册表中的能力可免于“普通操作按钮必须有同权限 API”校验，未注册的字段前缀仍会失败。
- **A3 导出与状态**：新增 `1212` 用户导出按钮、`1920`（`GET /system/user/export`）与 `1921`（`GET /system/user/field-policy`）。资源总数为 1 DIR + 10 MENU + 44 BUTTON + 93 API。新种子只为既有平台管理员显式补权并按实际变化更新版本，企业池/角色不自动继承字段能力。
- **A3 升级**：本批没有新增业务表或改写 V1~V4；通过正常 Flyway 流程应用新种子。原客户端提交邮箱/手机号时需要独立字段修改授权；未提交字段保留原值，伪造权限/存在标记字段会被请求校验拒绝。
- **A4 审计**：`V5__audit.sql` 新增 `lx_sys_audit_outbox`（业务同事务 outbox）、`lx_sys_audit_receipt`（去重摘要，不随保留期清理）与 `lx_sys_audit_event`（检索正文）三张全局表；均不使用外键关联可删除业务对象或租户，由审计专用 JDBC 适配显式校验租户，不加入 MyBatis 租户忽略清单。正文按保留期清理，保留期默认 90 天。
- **A4 资源种子**：新增审计菜单 `3300`、导出按钮 `3301` 与 3 条 API `1930~1932`；资源总数为 1 DIR + 11 MENU + 45 BUTTON + 96 API；仅既有平台管理员实际新增授权时递增会话版本，企业权限池与角色不自动继承。
- **A4 队列前提**：Auth/BFF 审计先写入 Redis Stream `lx:{audit-<SOURCE>}:pending`，Relay 收到中心明确 ACK 后才 `XDEL`；Redis 必须启用 AOF（本地 compose 已配置 `appendonly yes` 与持久卷），并设置 `AUDIT_REDIS_DURABILITY_CONFIRMED=true`。未确认持久化或队列满时失败关闭，不静默丢审计。
- **A5 OIDC 绑定**：`V6__oidc_binding.sql` 新增 `lx_sys_oidc_binding(tenant_id, issuer, subject) -> user_id` 与用户索引，不建业务外键；删除用户由应用服务同事务清理绑定，租户删除仍受既有用户存在保护。只按受控租户、issuer、subject 精确映射本地用户，不按邮箱自动合并，不自动授予角色。
- **校验和不一致** 时停止升级，保留现场，从已发布制品还原脚本并检查部署版本。禁止直接删除或改写 Flyway 历史记录。
- **V16 用户会话与资源版本**：新增用户级 `user_session_version`、资源 `revision`、用户表策略刷新触发器和活跃可见菜单路由唯一索引。迁移前会检查重复路由并明确失败，需先人工合并。新 System 同时校验 JWT `tsv`/`uv`，缺少 `uv` 按 0 兼容；资源更新/删除必须提交 `expectedRevision`。应用回退时保留新增列、触发器和索引，禁止回退迁移。
- **V17 文件清理租约**：为 `lx_file_cleanup` 增加 `kind`、`lease_until` 和 `claim_token`。`UPLOAD` 意图由上传心跳续租，`DELETE` 意图用于显式删除和失败补偿；worker 先短事务领取，再事务外删除对象，最后按令牌完成或重试。应用回退时保留新增列和待清理任务，禁止回退迁移。
- **V18/V21 API-Key 密文修订**：保存重加密前后密文与 SHA-256 摘要，不参与 APISIX 同步租约。V21 允许同一绑定保留多个活跃修订，回退按最新修订执行；应用回退前必须先运行显式 v2→v1 降级并校验，禁止直接删除迁移对象。
- **V19 审计归档**：按租户建立独立 SHA-256 哈希链，校验序列、前序哈希、身份列与正文；历史回填由有界后台任务执行。归档证据不随查询正文保留期清理。
- **V20/V23 通知中心**：增加通知类型、用户偏好与收件箱索引；V23 补齐渠道状态聚合所需的 recipient/channel/state 与回执时间索引。批量已读每次最多 1000 条。
- **V22 开发者门户重放**：只保存规范化 HMAC 签名的 SHA-256 摘要，通过主键冲突跨实例原子去重，并定期清理过期记录；不保存 Secret 或原始签名。

## 本地引导

仅在全新、隔离开发库完成 Flyway 后设置 `LX_DEV_ADMIN_PASSWORD`（12 至 72 字节），通过 psql 16 执行 `psql -X -v ON_ERROR_STOP=1 -f lucidx-deploy/sql/dev/seed-platform-admin.sql`。需 pgcrypto 扩展及创建权限。重复执行会重设管理员口令并给开发管理员补齐资源。生产环境禁止执行开发种子。

## 常用命令

```powershell
# 底层通过 Testcontainers 验证迁移与种子（Docker 可用）
mvn -pl lucidx-services/lucidx-system "-Dlucidx.testcontainers=true" "-Dtest=BaselineMigrationTest,TenantSeedTest,DictMigrationTest,ApiKeyMigrationTest,OrganizationMigrationTest,ResourceSeedTest" test

# 开发/演示环境手工初始化平台管理员（仅 dev）
psql -h <host> -U postgres -d lucidx -f lucidx-deploy/sql/dev/seed-platform-admin.sql
```

## 构建打包映射

`lucidx-system/pom.xml` 通过两个 `<resource>` 目录将脚本汇总到同一个 classpath 位置：

- `lucidx-deploy/sql/migration/V*.sql` → `db/migration/`
- `lucidx-deploy/sql/seed/R__*.sql` → `db/migration/`

Flyway 执行顺序：`V*` 版本迁移按版本号升序执行，随后执行 `R__*` 可重复种子。

System 只打包上述两级目录中的直属脚本。扩展目录独立打包，启用方式、迁移历史表和回退条件见 [可选模块操作说明](../../docs/ops/EXTENSIONS.md)。V11 的 PostgreSQL 语句级触发器维护权限修订号，导入和恢复不得在业务流量中绕过触发器。V12、V14 分别补齐审计隔离、游标与 API-Key 对账索引。

## 审计大表月度维护

V13 仅安装过程。由表所有者先在恢复副本上检查耗时、额外磁盘、授权、数据库复制、长事务及依赖，再预约写入暂停窗口。默认阈值 1,000 万行，预建未来 3 个 UTC 自然月，可选 1 至 12 个月。低于阈值时保留普通表。先确认备份可恢复并让应用队列有足够余量。

```sql
CALL lx_prepare_audit_partitions(10000000, 3);

SELECT relid, parentrelid, isleaf
FROM pg_partition_tree('lx_sys_audit_event'::regclass)
ORDER BY relid;
```

- 过程需要独占锁，锁等待上限 5 秒。该上限不包括建索引、分区校验与数据扫描耗时。自定义视图、触发器、权限或分区冲突可能使操作中止。排查原因后重新评审，不可删除安全约束以绕过检查。
- 原表作为默认分区接收历史、当前月和迟到事件。每月在维护窗口续建未来月份，漏建时先检查默认分区是否已有将来事件。按 UTC 边界核对分区归属，验证总行数、首尾时间、租户过滤、游标、收据关联与重复投递。旧数据未自动拆分。
- 按 [PostgreSQL 分区约束](https://www.postgresql.org/docs/16/ddl-partitioning.html)，父表唯一约束含 `occurred_at`。全局事件 ID 的去重依赖 `lx_sys_audit_receipt` 主键及同一事务内的批量写入。禁止绕开收据直接插入或删除正文。应用回退时保留分区和收据。已写入新事件后不能仅将默认分区改回原表。

V15 在现有 API-Key 绑定上追加操作、租约和联动标记，默认只同步标签。旧版对账器无法识别待删除和待写凭证的记录。
升级、回退和故障补偿先按[同步操作说明](../../docs/implementation/security.md)排空旧写入并检查待办。

V16 的用户级撤销、资源乐观并发和文件事务边界升级/回退步骤见[生产安全说明](../../docs/implementation/security.md#阶段-a用户级撤销资源版本与文件事务边界)。
