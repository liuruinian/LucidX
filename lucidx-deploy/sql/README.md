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
│   └── V5__audit.sql           # 审计 outbox、去重凭证与事件表；不建业务外键
├── seed/                       # Flyway 可重复种子（校验和变化时重跑，必须幂等）
│   ├── R__tenant_seed.sql      # 平台租户（id=1, platform, PLATFORM）
│   ├── R__dict_seed.sql
│   ├── R__resource_seed.sql
│   ├── R__organization_resource_seed.sql # A1 菜单/按钮/API；平台管理员补权幂等
│   ├── R__data_scope_resource_seed.sql # A2 角色目录 API；只显式补权平台管理员
│   ├── R__field_permission_resource_seed.sql # A3 字段能力与用户导出；企业显式授权
│   └── R__audit_resource_seed.sql # A4 审计菜单/按钮/API；仅平台管理员显式补权
└── dev/                        # 开发/演示环境手工脚本，不打包进 Flyway
    └── seed-platform-admin.sql
```

## 约定

- **migration/**：文件名 `V{序号}__{说明}.sql`。`V1__baseline.sql` 是最终结构（统一资源树、字典双表、API-Key/APISIX 三表，物理删除、不含 `del_flag`，唯一索引为普通唯一索引）；`V2__product_package.sql` 在此基础上追加产品包、套餐资源闭包与租户联系人/域名/`package_id` 字段。已部署的版本脚本禁止修改内容，后续变更一律追加新版本（如 `V3__...sql`），避免 Flyway 校验和失败。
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
- **历史校验和**：若既有开发库早于外部格式化提交 `905a579`，已应用迁移文件的 Flyway 校验和会与当前文件不同；核对表、索引与约束确已存在后，执行 Flyway `repair`（或更新 `flyway_schema_history` 对应版本 checksum）再启动，由 Flyway 继续应用未执行的新版本（如 V5/V6），不要删除业务数据或改动已发布迁移语义。

## 存量开发库的历史对齐（仅旧基线整理阶段）

以下为早期 V1 基线整理的历史操作，**不得在已执行当前 V2 产品包、V3 组织目录或 V4 数据范围的数据库上重跑**。当前升级只追加版本并正常校验，不删除合法迁移历史。

开发库此前若执行过旧版 `V1~V6` 增量迁移，在脚本合并为单基线 `V1` 后，需要先执行一次 Flyway `repair` 对齐 `V1` 的校验和，再清理历史表中已舍弃版本记录：

```sql
DELETE FROM flyway_schema_history
WHERE version IS NOT NULL AND version <> '1';
```

仅 `repair` 会把已从本地删除的 `V2~V6` 留成 `FUTURE_SUCCESS`，会干扰后续新增的 `V2` 版本，因此必须同时删除这些历史行。上述操作只修改 `flyway_schema_history`，不会修改业务表结构与数据；不要用 `clean` 清空开发数据。修复完成后服务启动时 Flyway 校验通过，种子脚本因未变化无需重跑。

删除本地迁移脚本后重新构建或运行测试前需要先 `mvn clean`（或清理 `target/classes/db/migration`），否则 Maven 资源拷贝不会自动删除 `target` 中的旧 SQL 文件。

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
