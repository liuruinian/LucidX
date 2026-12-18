# LucidX SQL 基线与种子整理设计

- 日期：2026-12-16
- 状态：已实施并验收
- 范围：`lucidx-deploy/sql/migration`、`lucidx-deploy/sql/seed`、Flyway 测试、开发库历史对齐

## 1. 背景与目标

开发环境数据库结构与数据均已是最新，历史增量脚本 V1~V6 不再具有独立保留价值，且互相叠加后阅读成本高。本次将迁移脚本合并为最终单基线，保留必要种子，并清理仅针对已废弃增量迁移的测试。

## 2. 整理结果

### 2.1 迁移脚本

`migration/` 只保留一个最终基线：

```text
lucidx-deploy/sql/migration/
└── V1__baseline.sql
```

`V1__baseline.sql` 由历史 V1~V6 合并而成，一次建齐 12 张表：

- 系统基础：`lx_sys_tenant`、`lx_sys_user`、`lx_sys_resource`、`lx_sys_role`（含 V2 审计列）、`lx_sys_role_resource`、`lx_sys_user_role`、`lx_sys_tenant_resource`；
- 字典：`lx_sys_dict_type`、`lx_sys_dict_item`；
- API-Key：`apisix_ak_custom_binds`、`apisix_ak_custom_routes`、`apisix_openapi_routes`。

最终口径直接写入基线：

- 统一物理删除，不含 `del_flag` 列与相关检查约束；
- 唯一索引与普通索引均为普通索引（无 `WHERE del_flag`）；
- 保留 JSONB 字段、业务 CHECK 约束、表/列注释与审计列；
- 菜单管理标识统一为 `system:menu:*` / `/system/menu`。

删除脚本：`V2__role_audit_columns.sql`、`V3__dict_tables.sql`、`V4__apikey_tables.sql`、`V5__physical_delete.sql`、`V6__rename_resource_to_menu.sql`。

### 2.2 种子脚本

保留三个领域种子（均为当前完整基础数据且幂等，不需要合并或丢弃）：

- `seed/R__tenant_seed.sql`：平台租户（`id=1`、`tenant_code=platform`、`tenant_type=PLATFORM`、`ROW`、`ACTIVE`、`session_version=0`），登录与平台管理员依赖该行；
- `seed/R__dict_seed.sql`：2 个内置字典类型 + 4 个字典项；
- `seed/R__resource_seed.sql`：1 DIR + 6 MENU + 23 BUTTON + 60 API 的完整资源树与平台管理员 API-Key 授权补齐；
- `dev/seed-platform-admin.sql` 保持仅 dev 手工脚本，不打包。

### 2.3 测试调整

- `BaselineMigrationTest` 改为最终单基线验收：12 张表齐全、只有 V1 一个版本迁移记录、无 `del_flag`、9 个唯一索引均为普通索引、重复 migrate 幂等。
- 保留 `DictMigrationTest`、`ApiKeyMigrationTest`、`ResourceSeedTest`。
- 删除仅针对废弃增量路径的 `PhysicalDeleteMigrationTest`、`MenuRenameMigrationTest`。

### 2.4 存量开发库对齐

开发库此前在 Flyway 已执行 V1~V6。基线合并后执行一次：

1. Flyway `repair` 对齐 `V1__baseline.sql` 的新校验和；
2. 清理历史表中已舍弃的旧版本记录：`DELETE FROM flyway_schema_history WHERE version IS NOT NULL AND version <> '1'`；
3. 不改业务表结构与数据，不使用 `clean`。

只做 `repair` 时旧 V2~V6 会保留为 `FUTURE_SUCCESS`，会干扰后续新增的 V2，因此必须同时清理旧版本行。

## 3. 验收结果

| 项                     | 结果                                                                                                                   |
|-----------------------|----------------------------------------------------------------------------------------------------------------------|
| 迁移与种子测试               | `BaselineMigrationTest` 7、`TenantSeedTest` 2、`DictMigrationTest` 3、`ApiKeyMigrationTest` 3、`ResourceSeedTest` 6 全部通过 |
| 后端 `lucidx-system` 测试 | 全量通过（含集成、ArchUnit、迁移测试）                                                                                              |
| 开发库 Flyway 历史         | V1 校验和对齐，V2~V6 历史行已清理，历史只保留 V1 + 可重复种子；已执行 `tenant seed` 补齐平台租户，`validate` 通过                                        |
| 服务启动                  | 重启 `lucidx-system` 健康检查 200，Flyway 校验通过，无多余迁移                                                                        |
| 浏览器/E2E               | 菜单管理、登录导航与核心接口正常，Playwright 冒烟通过                                                                                     |
