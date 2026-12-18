# “资源管理”重命名为“菜单管理”设计

- 日期：2026-12-16
- 状态：已实施并验收
- 范围：前端菜单管理页、后端 ResourceController 外部映射、权限标识/资源编码/API 路径、数据库种子与 V6 迁移、测试与文档

## 1. 目标

页面实际维护目录 / 菜单 / 按钮 / 接口统一资源树，用户理解为“菜单管理”更贴切。本次采用**前后端全量改名**：所有对外标识迁移为 `menu` 语义，后端统一资源树领域模型保留 `Resource*` 命名。

## 2. 设计决策

| 议题       | 决策                                                                                                                                              |
|----------|-------------------------------------------------------------------------------------------------------------------------------------------------|
| 前端路由     | `/system/resource` → `/system/menu`                                                                                                             |
| 前端组件路径   | `system/resource/index` → `system/menu/index`                                                                                                   |
| 前端目录/API | `views/system/resource` → `views/system/menu`；`api/resource.ts` → `api/menu.ts`；helper 改 `menuTree.ts` / `menuForm.ts`，弹窗改 `MenuFormDialog.vue` |
| 页面名称     | 侧栏菜单名与页面标题改为“菜单管理”；页面内“新建资源/共 X 个资源”等节点级文案保留（资源树包含 DIR/MENU/BUTTON/API）                                                                         |
| 后端接口     | `ResourceController` 映射 `/system/resource` → `/system/menu`；`@PreAuthorize` 权限串同步为 `system:menu:*`                                              |
| 后端领域模型   | 保留 `Resource*`（统一资源树领域模型不因页面改名而误导为仅管理 MENU）                                                                                                     |
| 资源编码与权限  | 1400~1403 与 1830~1834 的 `resource_code` / `perms` 从 `system:resource:*` 迁移为 `system:menu:*` / `system:menu:api:*`；API 路径同步 `/system/menu/**`    |
| 存量角色授权   | 资源主键（1400~1403、1830~1834）保持不变，`lx_sys_role_resource` 无需重写，已有角色自动保留授权                                                                            |
| 旧 JWT 兼容 | V6 迁移递增全部租户 `session_version`，旧令牌失效后重新登录换取新权限标识                                                                                                 |
| 新库与老库兼容  | 更新 `R__resource_seed.sql` 供新库直接落新标识；新增 `V6__rename_resource_to_menu.sql` 更新已有库（新库 V6 无行可更新，由更新后的种子插入新标识）                                        |

## 3. 改动清单

- 数据库：`lucidx-deploy/sql/migration/V6__rename_resource_to_menu.sql`、`seed/R__resource_seed.sql`、`sql/README.md`。
- 后端：`ResourceController` 路径与权限串；新增 `MenuRenameMigrationTest`，更新 `ResourceSeedTest`。
- 前端：`src/views/system/menu/**`、`src/api/menu.ts`、`demoNavigation.ts`、角色页/工作台/登录页的 `getMenuTree` 引用、`DesignSystemView` 样例、E2E `menu.spec.ts` 及 auth/provisioning 断言。
- 文档：`docs/DDD-COLA架构编程规范.md` 当前接口/权限/前端 helper 路径同步；本设计文档与进度记录。

## 4. 验收结果（2026-12-16）

| 项                                           | 结果                                                                                   |
|---------------------------------------------|--------------------------------------------------------------------------------------|
| 前端单测                                        | 28 个测试文件 / 87 个用例通过（菜单页 21 个用例）                                                      |
| 前端 lint / type-check / format:check / build | 全部通过（815 modules）                                                                    |
| 后端 `lucidx-system` 测试                       | 全量通过（含 `MenuRenameMigrationTest`、`ResourceSeedTest` 6 例、`BaselineMigrationTest` 6 例） |
| Playwright 全量 E2E                           | 5 passed（API-Key、登录导航、字典、菜单管理、租户角色用户链路）                                              |
| 云端 PostgreSQL                               | 已应用 V6，`flyway_schema_history` 到 version 6，`resource seed` 重跑成功                      |
| 真实浏览器                                       | `/system/menu` 可访问，侧栏与页面标题显示“菜单管理”，菜单行显示 `system:menu:list`                          |
