# LucidX 项目执行补充

采用 [AGENTS.MD](AGENTS.MD) 与 [JAVA_CODING_GUIDELINES.md](JAVA_CODING_GUIDELINES.md) 公司基线 1.0。
仓库未登记已批准例外，也未指定公司规范负责人。例外、负责人和有效期以公司统一台账为准。
对不符合基线的存量模块按迭代治理，安全、正确性和数据保护红线立即生效。门禁未覆盖的条款仍须审查。

## 基线和边界

- 后端使用 JDK 21、Spring Boot 4.1.3、Framework 7、Jakarta EE 11 和 Servlet 6.1。
  具体依赖由 `lucidx-parent` 与 `lucidx-dependencies` 管理。用 [Maven Wrapper](https://maven.apache.org/tools/wrapper/)
  3.3.4 的 [only-script 模式](https://maven.apache.org/tools/wrapper/maven-wrapper-plugin/wrapper-mojo.html)
  下载 Maven 3.9.16，分发包的 SHA-256 固定在 `.mvn/wrapper/maven-wrapper.properties`。
  Linux 用 `sh ./mvnw`，Windows 用 `.\mvnw.cmd`。凭据只从用户设置或部署环境引入。
- 首版支持 PostgreSQL 16 和 ROW 多租户。 [迁移约定](lucidx-deploy/sql/README.md) 适用于增量版本及可选模块。
  已应用的版本文件保持字节一致。H2 与纯模拟测试不能替代真实 PostgreSQL、Redis 和升级库验证。
- [架构规范](docs/DDD-COLA架构编程规范.md) 约束模块依赖。服务间只依赖 API 契约。System 复杂用例遵循
  Adapter → App → Domain ← Infrastructure，领域层与中间件解耦。操作授权、租户、数据范围及字段权限分层验证。
  共享组件不能反向引用服务实现。可选扩展单独测试，默认关闭。
- 新增 Web JSON 使用 Jackson 3。历史兼容代码涉及授权持久化和 JSON 契约，迁移须验证新旧数据并给出回退窗口。
  生成文件按 [代码生成说明](docs/codegen/README.md) 区分所有权，模板产物通过生成器更新。
- 本地演练只连接新建的隔离服务。真实环境需要另行授权。测试和交付证据不得保存密钥、会话、完整日志或生产数据。

## 在仓库根目录运行

PowerShell 7 需要可用的 JDK 21、Python 3.11+、Docker 和 Node.js 22.12+。
安装 `.github/requirements.txt` 中的依赖。前端在干净工作区执行 `npm.cmd --prefix lucidx-fe ci` 并安装 Chromium。
没有现成父 POM 和 BOM 时，先依次运行以下命令。遇到失败立即处理，保留退出码。

```powershell
.\mvnw.cmd -B -ntp -N install -f lucidx-parent/pom.xml
.\mvnw.cmd -B -ntp -N install -f lucidx-dependencies/pom.xml
```

| 环节 | 命令 |
| --- | --- |
| 构建与安装 | `.\mvnw.cmd -B -ntp clean install "-Dlucidx.testcontainers=true"` |
| 格式及静态分析 | `.\mvnw.cmd -B -ntp -f .github/quality/pom.xml validate` |
| 只检查 Java 格式 | `.\mvnw.cmd -B -ntp -f .github/quality/pom.xml org.apache.maven.plugins:maven-checkstyle-plugin:3.6.0:check` |
| 空白检查 | `git diff --check` |
| 单元与架构 | `.\mvnw.cmd -B -ntp -Punit-tests clean install` 随后执行 `python .github/scripts/check_test_reports.py --mode unit` |
| 集成与覆盖率数据 | `.\mvnw.cmd -B -ntp clean verify "-Dlucidx.testcontainers=true"` |
| 检查报告和 JaCoCo | `python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD` |
| 模块、BOM 和 Enforcer | `python .github/scripts/check_build_policy.py --exercise-enforcer` |
| 工作区与暂存区秘密检查 | `python .github/scripts/check_secrets.py` 和 `python .github/scripts/check_secrets.py --staged` |
| 自动化工具测试 | `python -m unittest discover -s .github/scripts -p 'test_*.py'` |
| 基线与生成产物漂移 | `python .github/scripts/check_baseline.py` 和 `python .github/scripts/check_generated_artifacts.py --require-installed --standalone` |
| 生产配置拒绝测试 | `python -u lucidx-deploy/scripts/verify_production.py` |
| 本地全栈与安全探针 | `python -u lucidx-deploy/scripts/run_local_stack.py stack` |

- 先读单元报告再 clean。集成检查紧跟真实集成构建，CI 的覆盖率基点使用实际合并基点 SHA。
  [.github/test-gates.json](.github/test-gates.json) 规定必需套件，common、domain 行覆盖率至少 70%，变更行至少 60%。
  无测试、缺套件、集成跳过与覆盖率不足均阻断验收。
- 格式化使用 [.editorconfig](.editorconfig) 仅作用于修改范围。Java 使用 UTF-8、LF、Tab 和 120 字符硬上限。
  [Checkstyle](https://maven.apache.org/plugins/maven-checkstyle-plugin/check-mojo.html)
  覆盖本轮新建的 Java 文件，以及容错 Starter、BFF 会话、鉴权、代理、Gateway 准入、API-Key 和 APISIX 等本轮接入文件。
  [确切范围](.github/quality/pom.xml) 同时匹配生产和测试，新增范围不得移除原检查。
  [PMD](https://maven.apache.org/plugins/maven-pmd-plugin/pmd-mojo.html)
  对全部模块的生产及测试源执行[安全、并发和错误检查](https://docs.pmd-code.org/latest/pmd_rules_java.html)。
  存量文件需随所属模块迁移，局部格式通过不代表全仓合规。
- 前端在 `lucidx-fe` 按顺序执行 `npm.cmd run type-check`、`npm.cmd run lint`、`npm.cmd run test:unit`、
  `npm.cmd run format:check`、`npm.cmd run build` 与 `npm.cmd run test:e2e:fixtures`。隔离验证须使用空闲回环端口。
- 安全扫描结果必须人工确认。工作区秘密与静态规则检查不能替代依赖、镜像、IaC 扫描及正式安全评审。
  版本、变更、证据和剩余风险见[实施记录](docs/implementation/README.md)。
