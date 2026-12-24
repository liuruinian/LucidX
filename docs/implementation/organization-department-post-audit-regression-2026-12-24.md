# 组织、部门、岗位与审计页面回归报告

日期：2026-12-24
范围：System 管理台的组织、部门、岗位和审计记录页面
环境：Windows、本地隔离 PostgreSQL 16、Redis、四服务真实栈、Chromium

## 本轮变更

- 组织、部门和岗位的查询结果新增 `revision`，编辑与删除请求携带页面读取时的版本。
- 后端在同一事务内核对版本，并在数据库更新或删除条件中再次核对 `updated_at`。旧版本提交会返回冲突提示，无法覆盖较新的修改。
- 组织、部门和岗位删除保留原有引用保护与审计切面。兼容旧调用方的无版本服务方法仍然可用。
- 部门页面失败重载时清空旧树和旧列表，避免把过期数据继续展示为可操作状态。
- 审计页面在不超过 640 像素时切换为卡片式记录布局，详情对话框在 390 像素下保持可读且不产生页面横向溢出。
- 新增真实服务浏览器回归 `lucidx-fe/e2e/audit.spec.ts`，覆盖平台管理员导出、读取权限用户隐藏导出、游标过期提示和移动端详情。

## 验证结果

| 验证项 | 命令或范围 | 结果 |
| --- | --- | --- |
| 后端并发保护与组织目录 | `mvnw -B -ntp -pl lucidx-services/lucidx-system -am -Dtest=OrganizationServiceIntegrationTest,OrganizationAuthorizationTest,DepartmentHierarchyTest,OrganizationModelTest -Dsurefire.failIfNoSpecifiedTests=false test` | 32 个用例通过，0 失败，0 跳过 |
| 部门大数据量 | `OrganizationServiceIntegrationTest.departmentTreeShouldReadOneThousandFlatNodesWithoutTruncation` | 1000 个平级部门完整读取，未截断 |
| 部门深层级 | `organizationTree.test.ts` | 100 层前端树展开、祖先上下文和深度保持通过。后端既有 64 层上限校验仍生效，超过上限会拒绝保存 |
| 前端单元测试 | `npm.cmd --prefix lucidx-fe run test:unit` | 56 个文件、309 个用例通过 |
| 前端类型、静态检查和构建 | `npm.cmd --prefix lucidx-fe run type-check`、`npm.cmd --prefix lucidx-fe run lint`、`npm.cmd --prefix lucidx-fe run build` | 全部通过 |
| 前端格式和空白 | 修改文件执行 `npx prettier --check ...`、`git diff --check` | 通过 |
| 组织相关浏览器夹具 | `npm.cmd --prefix lucidx-fe run test:e2e:fixtures` | 14 个用例通过。包含组织新建、引用拒删、部门树、岗位编辑、只读权限和 390 像素界面 |
| 审计真实服务浏览器回归 | 隔离四服务栈执行 `npx playwright test e2e/audit.spec.ts --workers=1` | 3 个用例通过 |

审计真实服务回归在临时数据库中补充了隔离审计记录和读取权限观察员账号。游标过期用例先读取真实服务首页，再由浏览器层注入一次受控的 409 过期响应，验证页面保留上一页并显示重新加载提示。导出请求和权限判断仍经过真实 BFF、Gateway、System 与数据库。

## 未关闭项

- 全量质量工程命令仍会报告 API Key 提交中已有的 8 个 Checkstyle 导入问题，涉及 `ApiKeyController.java`、`ApiKeyAuthorizeCmd.java` 和 `ApiKeyServiceIntegrationTest.java`。本轮未把无关 API Key 机械整理混入本提交。
- 本轮未连接远端环境，也没有执行真实客户验收。浏览器回归只使用本地隔离栈和临时数据。
- 100 层树属于前端渲染契约检查。后端保存边界仍为 64 层，这是领域校验的既有上限，超出时会返回拒绝而不是进入查询树。
