# 生成业务域

在仓库根目录使用 JDK 21。空 Maven 缓存先按根目录说明安装父 POM 和 BOM。生成器使用独立的命令行 JAR，不启动 Spring Boot。

```powershell
mvn -B -ntp -pl lucidx-tooling/lucidx-codegen -am package
$jar = 'lucidx-tooling/lucidx-codegen/target/lucidx-codegen.jar'
$spec = 'docs/codegen/asset.json'
java -jar $jar validate --spec $spec
java -jar $jar plan --spec $spec
java -jar $jar generate --spec $spec
java -jar $jar generate --spec $spec --write
java -jar $jar check --spec $spec
```

[资产清单](asset.json)预留 V10。在未交付 V7 至 V9 的环境中请用独立副本演练，避免生产 Flyway 已执行 V10 后无法按序升级。`--root` 可指向有根 POM 和 `lucidx-deploy/sql/{migration,seed}` 的副本。`--spec` 相对执行命令的当前目录解析。先看 `plan` 中逐项列出的所有权、差异和集成工作，再决定是否落盘。

| 所有权 | 内容 | 首次生成之后 |
| --- | --- | --- |
| A | 结构代码、DTO、Mapper、页面、测试、服务契约 | 逐字节比对。漂移时 `check` 和普通写入都失败。只有保留生成标记且经过审核的文件才能用 `generate --write --update-generated` 替换。 |
| B | 领域规则与页面工具栏 | 只补缺失文件。手工内容由业务测试保护，重生成不会重置。 |
| C | 数据库版本、资源种子、独立服务 POM、启动配置与接入清单 | 只创建。已有版本号、资源区间或归属冲突就退出。清单发生结构变更时另写增量迁移，保留已执行版本。 |

写入前检查整批文件，不接受越界相对路径、符号链接或目录联接。已有 A 文件用同目录临时文件原子替换。请在可信、无其他进程写入的工作目录中运行。单个文件的原子替换无法代替跨文件事务，磁盘用尽或进程终止后需重新检查。移除过期模板输出时由维护者审核并删除，生成器不删除文件。

## 清单 v1

[JSON Schema](../../lucidx-tooling/lucidx-codegen/src/main/resources/schema/v1.json)限制清单大小、字段类型与允许的键。命令行还验证重复 JSON 键、跨字段关系、SQL 和资源占用。只接受一个不超过 1 MiB 的 JSON 文档。

- `service=system`、`packageName=com.lucidx.system`、`standalone=false` 会在 System 内创建切片。独立服务将 `standalone` 设为 `true`，服务名与业务域一致，包名为 `com.lucidx.<service>`。
- `domain` 使用小写字母开头的短标识，`entity` 使用同名 PascalCase。表名以 `lx_` 起始，以 `_<domain>` 结束，禁止占用 `lx_sys_`。路由为 `/<service>/<domain>`，组件为 `<service>/<domain>/index`。
- 首列 `code` 为租户内唯一的非敏感字符串。普通字段必填，支持 `STRING`、`INTEGER`、`BOOLEAN`。字符串显式指定长度。受保护字符串可以选择 `EMAIL`、`MOBILE`、`REDACT`。客户端不能指定归属。未提交敏感字段表示保留原值，显式提交空值也要求写权限。
- 保留 `ROW`、三个归属列、审计和数据范围。分页与详情共用 `list`，写动作使用 `create/update/delete`。一个域占 9 个资源，每个敏感字段再占 3 个。资源 ID 在 100000 至 99999999 内选未占用的闭区间。复核仓库以外的数据库占用，部署前先备份。生成器识别仓库约定的迁移文件名、单表 DDL、资源元组和 `-- lucidx-resources` 声明，无法静态推断任意动态 SQL。
- 将 `lucidx.business.<domain>.enabled` 设为 `true` 才开放业务 Controller。启用前检查数据库、会话版本、授权、归属和审计。租户权限池与角色均需显式授权，字段读写需与当前操作在同一有效角色上。API 预留给 Gateway，浏览器经 `/bff/api`，ID 与分页总数保持字符串。
- 生成的独立服务还要求维护者按其 `INTEGRATION.md` 接入根 POM、BOM、System 字段注册、Nacos、Gateway、Compose 和内部凭据。独立服务持久化独立的本地审计流水，跨服务查询策略须经过带内部令牌的 System 契约。放行前需验证远端不可用时请求失败关闭。

## 验收与回退

`python .github/scripts/check_generated_artifacts.py` 在临时目录重新生成示例，比对[全部输出摘要](golden/asset.sha256.json)，验证二次生成、A 漂移以及 B/C 自定义内容保护。`--require-installed` 进一步要求当前工作树包含完整示例。`--standalone` 在临时副本登记库存服务并运行真实容器集成测试，需要 Docker 和 Maven。`--write-example` 只在明确需要将示例写入当前副本时使用。变更模板后须审查生成差异再更新基准，CI 不自动刷新期望值。

未上线时按计划逐项恢复 A 类输出，保留 B、C 与已有用户工作。已上线时先关闭开关、移除入口与显式授权，刷新租户会话，回退兼容应用版本。保留数据库迁移历史与审计数据，若确需数据恢复，单独执行备份恢复流程。

命令解析使用 [Picocli](https://picocli.info/)，清单使用 [networknt JSON Schema Validator](https://github.com/networknt/json-schema-validator) 的 Draft 2020-12 支持。模板使用 [FreeMarker 的方括号插值](https://freemarker.apache.org/docs/api/freemarker/template/Configuration.html)，避免与 MyBatis、Maven 和 TypeScript 占位符冲突。`.ftl.txt` 保留源码的原始空白和标签。标识符限制参考 [PostgreSQL 16 关键字](https://www.postgresql.org/docs/16/sql-keywords-appendix.html)，落盘语义参考 [JDK 21 Path](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/nio/file/Path.html) 和 [Files](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/nio/file/Files.html)。
