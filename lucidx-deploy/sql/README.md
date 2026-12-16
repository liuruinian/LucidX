# SQL 目录说明

本目录是 LucidX 数据库脚本的唯一事实源。`lucidx-system` 构建时会把 `migration/` 与 `seed/` 下的脚本汇总复制到 `classpath:db/migration`，由 Flyway 在服务启动时执行；`dev/` 不参与打包。

## 目录结构

```text
sql/
├── README.md
├── migration/                  # Flyway 版本迁移（按顺序执行，只追加不修改）
│   ├── V1__baseline.sql        # 最终单基线：12 张表一次建齐（原 V1~V6 已合并舍弃）
│   └── V2__product_package.sql # 共享库 SaaS：产品包/套餐资源双表 + 租户联系人/域名/package_id
├── seed/                       # Flyway 可重复种子（校验和变化时重跑，必须幂等）
│   ├── R__tenant_seed.sql      # 平台租户（id=1, platform, PLATFORM）
│   ├── R__dict_seed.sql
│   └── R__resource_seed.sql
└── dev/                        # 开发/演示环境手工脚本，不打包进 Flyway
    └── seed-platform-admin.sql
```

## 约定

- **migration/**：文件名 `V{序号}__{说明}.sql`。`V1__baseline.sql` 是最终结构（统一资源树、字典双表、API-Key/APISIX 三表，物理删除、不含 `del_flag`，唯一索引为普通唯一索引）；`V2__product_package.sql` 在此基础上追加产品包、套餐资源闭包与租户联系人/域名/`package_id` 字段。已部署的版本脚本禁止修改内容，后续变更一律追加新版本（如 `V3__...sql`），避免 Flyway 校验和失败。
- **seed/**：文件名 `R__{说明}.sql`。必须可重复执行，所有写入使用 `ON CONFLICT DO NOTHING` 或先查后写；内容变化会触发 Flyway 重跑。`R__tenant_seed.sql` 固定初始化平台租户（`id=1`、`tenant_code=platform`、`tenant_type=PLATFORM`），登录与平台管理员依赖该行；普通企业租户按需创建。
- **dev/**：仅用于本机开发、演示或排障的引导脚本，不进入 `classpath:db/migration`；不要放生产必需的变更。
- 需要新增全局表时，同时更新 `lucidx-system/src/main/resources/application.yaml` 的 `lucidx.tenant.ignore-tables` 与 `SystemBootstrapConfigTest`。
- 表结构使用物理删除，不再使用逻辑删除列。

## 存量开发库的历史对齐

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
mvn -pl lucidx-services/lucidx-system "-Dlucidx.testcontainers=true" "-Dtest=BaselineMigrationTest,TenantSeedTest,DictMigrationTest,ApiKeyMigrationTest,ResourceSeedTest" test

# 开发/演示环境手工初始化平台管理员（仅 dev）
psql -h <host> -U postgres -d lucidx -f lucidx-deploy/sql/dev/seed-platform-admin.sql
```

## 构建打包映射

`lucidx-system/pom.xml` 通过两个 `<resource>` 目录将脚本汇总到同一个 classpath 位置：

- `lucidx-deploy/sql/migration/V*.sql` → `db/migration/`
- `lucidx-deploy/sql/seed/R__*.sql` → `db/migration/`

Flyway 执行顺序：`V*` 版本迁移按版本号升序执行，随后执行 `R__*` 可重复种子。
