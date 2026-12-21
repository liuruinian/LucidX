# LucidX Java 规范核对与回归交接

2026-12-21，分支 `feat/lucidx-saas-platform`，基点 `0744b92627`。
按 [AGENTS.MD](../../AGENTS.MD) 和 [JAVA_CODING_GUIDELINES.md](../../JAVA_CODING_GUIDELINES.md)
1.0 执行。两份公司文件保持原样。项目执行入口见 [AGENTS.PROJECT.md](../../AGENTS.PROJECT.md)。

**当前结论为静态检查通过，整体合规和发布验收仍待确认。** 今天只在本地检查和修改，
按安排将变更后的回归留到 2026-12-22。未运行项目构建、单元、架构、集成、端到端或性能测试，
未连接真实客户环境。既往测试结果不覆盖这次改动。真实客户试点仍为发布阻塞项。

## 变更与风险

[机械整理记录](java-mechanical-2026-12-21.md)和[逐文件摘要](java-mechanical-2026-12-21.tsv)
单列格式、命名和等价写法。以下项目需要独立的代码审查与回归。

| 规范条款 | 本次改动 | 验证重点 |
| --- | --- | --- |
| §4、§5、§14 工程与代码 | Checkstyle 与 PMD 统一匹配所有模块的生产和测试路径。增加命名、字段注入、覆盖方法及生产代码 `var` 检查 | 新模块不能绕过检查，生成源码也要合规 |
| §5.2、§5.5 集合与空值 | 授权客户端、灰度路由、放行路径和租户忽略表使用防御性副本。统一响应、租户解析、字段保护等明确可空契约 | 验证 Spring 绑定，检查不可变集合的调用方。`resolveSelected` 返回 `Set<Long>`，仍按插入顺序迭代，已编译调用方须重新编译 |
| §5.6、§10.10 错误与日志 | 保留业务异常原因，HTTP 500 使用固定提示。签名工具仅保留错误类型和调用位置，避免解析消息泄密。响应和敏感配置的字符串表示隐藏载荷 | 服务器保留追踪线索，客户端与日志均不出现密钥、SQL、路径或身份数据 |
| §6.1、§6.4 依赖与配置 | 改用构造器注入。指标、通知、报表、追踪和 API-Key 对账改用类型绑定。24 个配置声明均启用校验，保留已有构造器和启动检查 | 检查开关关闭、缺项、边界、非法前缀和默认值。`ApiKeyProperties` 已迁到 `com.lucidx.system.config` |
| §6.5、§10 内部授权 | Auth、System 统一拒绝缺失、空白、重复及合并凭据。匹配应用上下文路径，禁止通过配置关闭 System 内部保护或漂移固定前缀。登录错误使用受控提示 | 覆盖上下文路径和 0、1、2 个请求头，验证非内部请求没有被误拦 |
| §6.6、§9 后台任务 | System 为五个固定延迟的触发器设置 5 个调度线程，保留各自的批次、租约和幂等边界。数据库连接池上限保持原值 | 核对并发触发、连接等待、队列延迟、重试和重复投递。线程数尚无改后压测结论 |
| §6.7 Spring Boot 4 | Servlet Web 模块与生成器改用 `webmvc` 及对应测试 starter。Gateway 和 BFF 显式提供 Bean Validation。MVC 字段保护、资源服务器、日志、OIDC、通知、普通 JSON 读写已用 Jackson 3 | 核对字段默认隐藏、掩码、显式原文、长 ID、金额、时区、错误响应和 APISIX 出站数字 |
| §7.7 领域边界 | 扩展 ArchUnit 对 Spring、持久化、Servlet、Jackson 和消息中间件的禁用依赖检查。补充 Spring JDBC 反例 | 未新建聚合或读写模型，沿用现有依赖方向与事务边界。运行所有架构测试确认 |
| §13、§14 测试与生成 | 补充配置边界、异常脱敏、集合保护、请求头和工程规则用例。99 处测试字段注入改为构造器注入，保留 Redis 限定符和持久化测试基类依赖 | 新用例仅已编写。没有执行失败复现或修复后回归，须在下一轮验证 |

## 当日静态检查

| 检查 | 结果及边界 |
| --- | --- |
| `.\mvnw.cmd -B -ntp -o -f .github/quality/pom.xml validate` | 独立质量工程通过。Checkstyle 14.5.0 覆盖 928 个 Java 文件，其中生产路径 677 个、测试路径 251 个。PMD 7.17.0 未报告违规 |
| `python .github/scripts/check_build_policy.py` | 模块依赖、启动类、生产代码与 Jackson 引用边界通过。未执行 Enforcer 正反场景 |
| `python .github/scripts/check_baseline.py` | POM、文档版本和 Nacos 配置契约一致 |
| `python .github/scripts/check_secrets.py` 和 `python .github/scripts/check_secrets.py --staged` | 工作区和暂存区离线规则均无命中。依赖漏洞、许可证、镜像与 IaC 安全评审仍待完成 |
| `git diff --check` | 未暂存改动的空白检查通过。两份公司文件原有暂存项单独保留 |
| 隔离模板与 JDK 源码检查 | 使用本机已有生成器加载当前模板，内嵌资产 18 个和独立服务 30 个 Java 文件均通过格式检查。对仓库和独立示例的 958 个文件使用本机依赖统一分析，0 个类型错误、4 条计划移除警告。未生成业务字节码，未验证各模块的真实编译类路径 |

## 待处理的兼容问题

1. **测试框架冲突。** 公司 §13.1 及 Agent §4.8 要求 JUnit 5。仓库使用 Spring Boot 4.1.3，
   本机该版本 BOM 管理 Spring Framework 7.0.11 与 JUnit Jupiter 6.0.3。
   [SpringExtension 官方要求](https://docs.spring.io/spring-framework/docs/7.0.x/javadoc-api/org/springframework/test/context/junit/jupiter/SpringExtension.html)
   指定 Jupiter 6.0 或更高版本。暂保留 BOM 版本，待公司规范维护方明确适用口径。
2. **四处 Jackson 2 核心引用。** `AuthorizationCodec` 保存授权对象的类型白名单，
   `LxRedisAutoConfiguration` 使用带类型的旧缓存值，`AuditJson` 的编码参与稳定摘要，
   `Manifest` 依赖现有 JSON Schema 校验接口。前两处各有 2 条弃用警告。
   路径清单只记录存量状态，新增引用会被阻断。迁移前须验证旧值读取、新值回读、禁止类型拒绝、摘要及生成结果一致性，
   并在隔离环境演练回退。不得在生产中清空缓存或重算旧摘要。参考 [Spring Boot 4 迁移指南](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide)。
3. **静态检查的边界。** 现有门禁没有证明所有公共接口的注释、空值约定、类成员顺序、用例时钟、
   网络总超时、事务内 I/O、可观测性及访问控制均符合规范。存量测试仍有读取当前时间的用例。
   剩余技术专用测试 starter 的适用范围需要通过模块依赖树和实际测试确认。不得把未验证项目记作通过。

### 规范反馈及例外申请草案

本表尚未提交公司台账，也未获得审批。两项应分别登记。

| 字段 | 测试框架版本 | 旧序列化兼容 |
| --- | --- | --- |
| 申请项目及范围 | LucidX 后端 Jupiter 测试 | 上述四处兼容代码 |
| 版本与条款 | 1.0，§13.1、AGENTS §4.8 | 1.0，§6.7、AGENTS §4.3 |
| 原因与风险 | 框架有最低版本要求，强制降级会影响 Spring 测试发现与执行 | 直接替换可能导致存量授权失效、缓存无法回读、审计摘要漂移或生成器行为变化 |
| 补偿控制 | 固定 BOM，检查已发现套件、失败项、跳过数和覆盖率 | 限定文件范围、保留类型白名单、禁止新增旧核心引用 |
| 整改与退出 | 公司确认兼容矩阵后按正式口径统一，复核测试发现 | 新旧样本互读与回退演练通过后逐项删除旧依赖及路径 |
| 责任人、审批人 | 均待指定 | 均待指定 |
| 例外编号、跟踪工单 | 均未登记 | 均未登记 |
| 生效、过期与复核日期 | 未生效，待审批明确 | 未生效，待审批明确 |

## 2026-12-22 本地隔离回归顺序

仅使用新建的本地依赖、合成数据和临时凭据。没有真实客户接入授权。完整命令与工具要求见
[项目补充规范](../../AGENTS.PROJECT.md)。本次未安排自动运行。

1. 在根目录复核补丁，执行工程脚本测试、生成漂移检查及 Enforcer 正反场景。缺少父 POM 或 BOM 时先用 Wrapper 安装。
2. 先跑全模块单元与 ArchUnit，再检查单元报告。重点看配置绑定、错误脱敏、真实 MVC 字段保护和认证过滤器。
3. 使用 Testcontainers 执行 PostgreSQL 和 Redis 集成，核对授权记录、缓存白名单、审计摘要、API-Key 对账、
   五类任务并发及数据库池。读取覆盖率和跳过项，保留完整失败证据的脱敏摘要。
4. 在新建的隔离栈验证真实 HTTP 登录、租户隔离、字段权限、退出和后台任务。负载测试与浏览器验证错峰执行。
   既往阶段的持续负载、延迟及客户试点阻塞项按原验收条件继续跟踪。

```powershell
python -m unittest discover -s .github/scripts -p "test_*.py"
python .github/scripts/check_build_policy.py --exercise-enforcer
.\mvnw.cmd -B -ntp -Punit-tests clean install
python .github/scripts/check_test_reports.py --mode unit
python .github/scripts/check_generated_artifacts.py --require-installed --standalone
.\mvnw.cmd -B -ntp clean verify "-Dlucidx.testcontainers=true"
python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD
python -u lucidx-deploy/scripts/verify_production.py
python -u lucidx-deploy/scripts/run_local_stack.py stack
```

`--base HEAD` 适用于本次尚未提交的工作区。若已提交，改用对应的变更前基点或实际合并基点。
