# 公司级 Java 编程规范（Spring 风格）

> 规范级别：公司级基线。  
> 规范版本：1.0。  
> 适用基线：Java 17+、Spring Boot 4.x、Spring Framework 7.x、Jakarta EE 11、Servlet 6.1。  
> 适用范围：公司全体 Java/Spring Boot 项目，不限于单一仓库或团队。  
> 风格参考：Spring Framework、Spring Boot、spring-javaformat。  
> 目标：让代码易读、易测、易改、易运维，并且在性能与安全上默认可靠。

## 1. 适用范围、规范术语与公司治理

### 1.1 适用范围

- 本规范适用于公司使用 Java 开发的服务、库、批处理任务、内部平台、微服务、模块化单体及存量系统改造。
- 新建项目 `MUST` 从项目初始化开始遵循本规范；存量项目按模块、迭代或风险分阶段采纳，但安全、正确性和数据保护红线立即生效。
- 非 Spring Java 项目可采纳语言、测试、安全、性能和工程纪律章节；Spring 专属章节按实际技术栈适用。
- 维护 Spring Boot 3.x 的旧项目可保留必要的兼容性约束，但新代码不得依赖已移除 API，并应制定升级计划。

### 1.2 规范层级与项目补充

公司级规范是统一基线，项目只能在更高约束或更具体的实现方式上补充，不得自行降低公司要求。

1. 法律法规、安全合规和公司强制性政策。
2. 公司级 Java 规范与 `AGENTS.MD` 模板。
3. 项目级补充规范、构建配置和测试约束。
4. 模块级约定与团队惯例。
5. 通用最佳实践。

项目级补充 `SHOULD` 放在 `AGENTS.PROJECT.md` 或 `docs/standards/project-supplement.md`，至少包含构建命令、模块边界、特殊依赖、既有兼容性和例外引用。公司级文件应作为只读基线同步，不在项目内直接改写；需要变更时向公司规范维护组织提交。

### 1.3 公司推广与落地

- 公司应维护统一规范仓库、Parent POM/BOM、项目 Archetype、格式化与 Checkstyle 配置、ArchUnit 规则模板、CI 模板和 `AGENTS.MD` 模板。
- 公司级规范应通过模板仓库或版本化产物分发，项目记录采纳版本，CI 检测规范漂移。
- 新项目 `MUST` 使用公司模板或通过等效检查证明符合规范。
- 存量项目采用“先安全红线、再工程门禁、后架构优化”的顺序推进，不要求一次性全量重构。
- 每个团队 `SHOULD` 指定规范推广负责人，负责模板接入、培训、例外跟踪和问题反馈。
- 推广材料应包括入门示例、正反例、迁移指南、常见问题和 FAQ，避免只发布文档。
- 培训应纳入新人入职、技术分享和关键岗位能力要求，并保留答疑与反馈渠道。

### 1.4 例外与兼容

- 任何 `MUST` 或 `MUST NOT` 的偏离都必须提交例外申请，禁止在项目内静默降低要求。
- 例外必须包含规则、范围、原因、风险、补偿控制、责任人、审批人、过期时间和跟踪工单。
- 安全、合规和数据保护类例外必须由安全或合规责任角色审批；架构类例外由公司架构治理角色审批。
- 例外应登记在公司统一台账，并在项目补充规范中引用；到期未续期视为不合规。
- 存量系统兼容性例外必须有迁移计划和复核日期，不得成为永久豁免。

### 1.5 规范治理与版本

- 本规范由公司架构治理组织牵头维护，安全、质量、平台工程和业务团队共同参与评审。
- 规范应使用明确版本、变更记录、生效日期和迁移指南；重大基线变化应提前公告并设置过渡期。
- 规范变更通过 RFC、评审和试点验证后发布，不允许单个团队自行修改公司级规则。
- 至少每季度复核一次；Spring Boot、Java、Jakarta EE 或安全基线发生重大变化时应及时专项评审。

### 1.6 度量与持续改进

公司级推广应关注以下指标，但不得将指标简单用于个人排名：

- 新项目模板接入率、存量项目分阶段采纳率。
- CI 规范检查通过率、架构违规数量、例外数量与平均存续时间。
- 线上逃逸缺陷、重复缺陷、安全漏洞和修复周期。
- 代码评审效率、构建时长、测试稳定性和发布频率。
- 开发者培训覆盖、常见问题重复率和规范满意度。

### 1.7 规范术语

- `MUST`：强制要求。违反时必须在代码审查或有效例外中说明。
- `SHOULD`：默认要求。偏离时需要给出可验证的理由。
- `MAY`：可选方案，按场景选择。
- `MUST NOT`：明确禁止。

## 2. 核心原则

1. **可读性优先于技巧**：代码首先服务于阅读、理解和修改。
2. **简单优先**：优先选择能解决问题的最简单方案，遵循 KISS、YAGNI。
3. **显式优于隐式**：明确依赖、事务边界、错误语义、空值契约和并发模型。
4. **组合优于继承**：用组合隔离变化，用继承表达真实的 is-a 关系。
5. **不可变优先**：值对象、DTO、配置快照和跨线程数据优先设计为不可变。
6. **安全默认开启**：认证、授权、输入校验、输出编码、超时和资源限制必须有安全默认值。
7. **性能基于证据**：先测量，再优化；禁止无基准的微优化和“看起来更快”的改写。
8. **改动最小化**：只修改解决问题所需的代码，不做无关格式化、重构或重命名。
9. **测试证明行为**：测试验证可观察行为，而不是验证实现细节。
10. **运维友好**：日志、指标、链路追踪、健康检查和错误信息必须支持定位问题。

## 3. 工程基线

- 项目 `MUST` 固定 Java 17+、Spring Boot 4.x、Spring Framework 7.x、Jakarta EE 11、Servlet 6.1 基线，并使用 Maven Wrapper 或 Gradle Wrapper。
- Spring Boot 4.x `MUST` 使用模块化 starter；`spring-boot-starter-classic` 与 `spring-boot-starter-test-classic` 仅可作为迁移过渡，完成迁移后必须移除。
- Jackson 3 是 Spring Boot 4.x 的默认 JSON 库；核心类型使用 `tools.jackson.*`，注解继续使用 `com.fasterxml.jackson.annotation.*`。
- 依赖版本 `MUST` 由 BOM、依赖管理或 lock 文件统一管理，禁止在业务代码中散落动态版本。
- 新项目 `SHOULD` 使用 Java 17 或更高版本；使用记录类、sealed class、模式匹配等特性时必须确认运行环境兼容。
- 源码 `MUST` 使用 UTF-8 编码、LF 换行，并在文件末尾保留换行。
- 生成代码 `MUST NOT` 手工修改；应修改生成模板或生成配置。
- 配置 `MUST` 外部化，并通过类型安全的配置属性校验；禁止把环境差异写死在业务代码中。
- 依赖升级、格式化和安全修复 `SHOULD` 与功能改动分开提交，便于审查和回滚。

## 4. 代码风格

### 4.1 缩进与空白

- Java 源码 `MUST` 使用 Tab 缩进，不使用空格缩进。
- `MUST NOT` 存在行尾空格。
- 方法体内 `SHOULD NOT` 保留无意义的空白行；较长方法应优先提取私有方法。
- 格式化工具 `SHOULD` 统一处理缩进、换行和导入顺序；开发者 `MUST NOT` 为格式化而格式化无关代码。

### 4.2 源码文件结构

一个 Java 源文件 `MUST` 按以下顺序组织：

1. 文件头或许可证声明（项目有要求时）。
2. `package` 声明。
3. `import` 声明。
4. 有且仅有一个顶层类型。

各部分之间使用一个空行分隔。文件名 `MUST` 与顶层类型名称一致。

### 4.3 Import 规则

导入 `MUST` 按以下分组，组间使用空行：

1. `java.*`
2. `javax.*`
3. `jakarta.*`
4. 其他第三方导入
5. `org.springframework.*`
6. 静态导入

进一步要求：

- 禁止通配符导入，包括 `import java.util.*` 和 `import static org.assertj.core.api.Assertions.*`。
- 生产代码 `SHOULD NOT` 使用静态导入；常量、枚举常量或第三方 DSL 的静态工厂方法可以例外。
- 测试代码 `MAY` 使用静态导入，尤其是 AssertJ 断言，但仍 `MUST NOT` 使用通配符。
- 未使用的导入 `MUST` 删除。

### 4.4 大括号与换行

- 非空代码块使用 K&R 风格：左大括号不另起一行，前面保留一个空格。
- `else`、`catch`、`finally` `MUST` 另起一行。
- 所有 `if`、`for`、`while`、`try` 等语句即使只有一条语句，也 `MUST` 使用大括号。
- 空代码块 `MUST` 说明原因，或使用可接受的变量名表达预期，例如 `catch (IOException ignored)`。
- 多行方法签名后 `SHOULD` 保留一个空行，使方法体更易识别。

示例：

```java
public String render(User user) {
	if (user == null) {
		throw new IllegalArgumentException("User must not be null");
	}
	return user.displayName();
}
```

### 4.5 行宽

- 目标行宽为 90 个字符。
- 90～105 个字符可以接受，但不应成为常态。
- 105～120 个字符允许但应避免。
- 单行 `MUST NOT` 超过 120 个字符。
- Javadoc 目标行宽约为 80 个字符。
- 长表达式换行时，逗号、`+`、`?`、`:`、`&&`、`||` 等分隔符应放在行尾。

### 4.6 命名

| 元素 | 规则 | 示例 |
|---|---|---|
| 类、接口、枚举、记录 | `UpperCamelCase` | `OrderService`、`PaymentResult` |
| 方法、变量、参数 | `lowerCamelCase` | `findById`、`orderId` |
| 常量 | `UPPER_SNAKE_CASE`，仅用于真正的常量 | `DEFAULT_PAGE_SIZE` |
| 测试类 | 默认 `*Tests`；项目已有约定时沿用 | `OrderServiceTests` |
| 测试方法 | 描述行为与条件 | `findWhenOrderDoesNotExistThrowsException` |
| 布尔变量或方法 | 使用 `is`、`has`、`can`、`should` | `isEnabled`、`hasPermission` |

进一步要求：

- 禁止使用单字母变量名，循环变量也应使用有意义的名称。
- `static final` 字段不一定是常量；`ThreadLocal`、集合、缓存等字段使用 `lowerCamelCase`。
- 名称应表达业务概念，避免 `data`、`info`、`manager`、`util` 等过度宽泛的命名。
- 包名使用全小写，按业务能力或技术边界组织，避免无意义的深层嵌套。

### 4.7 类成员顺序

类成员 `SHOULD` 按以下顺序组织：

1. 静态字段。
2. 实例字段。
3. 构造器。
4. 静态工厂方法。
5. JavaBean getter/setter（确需可变 Bean 时）。
6. 接口方法实现。
7. 其他方法。
8. `equals`、`hashCode`、`toString`。

私有或受保护方法应紧邻调用它的方法之后，避免把所有私有方法堆在文件末尾。字段顺序应反映业务重要性，而不是历史添加顺序。

### 4.8 This、Override 与 final

- 访问实例字段时 `MUST` 使用 `this`。
- 调用实例方法时 `SHOULD NOT` 使用 `this`。
- 覆盖或实现父类型方法时 `MUST` 添加 `@Override`。
- 局部变量和参数在不影响可读性时 `SHOULD` 按需使用 `final`；类和方法不应机械添加 `final`。
- 工具类 `MUST` 使用 `abstract` 或 `final`，并提供私有构造器防止实例化。

## 5. Java 语言与 API 设计

### 5.1 类型与泛型

- 禁止原始类型，泛型签名必须完整。
- 返回类型应面向调用者，优先返回接口或抽象类型，如 `List`、`Map`、`Stream`。
- 禁止为了一行代码而牺牲类型安全；强制转换必须有明确的不变量保证。
- 记录类适合不可变 DTO、值对象和 API 响应；`SHOULD NOT` 直接作为 JPA 实体。
- sealed class 适合表达封闭的业务类型集合；使用前必须确认团队与工具链支持。
- 生产代码 `MUST NOT` 使用 `var`；测试代码 `MAY` 在测试类内保持一致地使用。

### 5.2 集合与数组

- 声明集合时使用接口类型，实例化时选择具体实现。
- 不可变返回值 `SHOULD` 使用 `List.of`、`Set.of`、`Map.of` 或 `List.copyOf`、`Map.copyOf`。
- 接收集合参数时，如需保留引用，`MUST` 做防御性拷贝。
- 返回集合时 `MUST NOT` 返回 `null`，应返回空集合。
- 根据访问模式选择集合：频繁随机访问用 `ArrayList`，频繁包含判断用 `HashSet`，需要排序用 `TreeSet` 或明确比较器。
- 大集合 `SHOULD` 预设合理容量，但必须基于真实数据规模，避免过度预分配。

### 5.3 字符串与数值

- 循环中的字符串拼接 `MUST` 使用 `StringBuilder` 或 `StringJoiner`。
- 简单字符串拼接可直接使用 `+`，不要过度优化。
- 金额 `MUST NOT` 使用 `double` 或 `float`；使用 `BigDecimal`、整数最小单位或领域内的 Money 类型。
- `BigDecimal.equals` 与数值比较不同；数值比较使用 `compareTo`。
- 解析用户输入时必须处理异常、范围、精度和舍入模式。

### 5.4 Optional 与 null

- `Optional` `SHOULD` 主要用于返回值，不用于字段、参数或集合元素。
- 禁止无检查调用 `Optional.get()`；使用 `orElseThrow`、`orElse`、`ifPresent` 或模式匹配。
- 不应使用 `null` 表示空集合、空字符串或业务上的“无结果”；确需兼容既有 API 时必须明确契约。
- 公共 API 的空值契约 `MUST` 明确，优先使用 JSpecify 注解。

### 5.5 Nullability

- 项目 `SHOULD` 在 `package-info.java` 中使用 `@NullMarked` 声明默认非空。
- 可为空的参数、字段和返回值 `MUST` 使用 `org.jspecify.annotations.Nullable`。
- 禁止混用多个 nullability 注解体系。
- 覆盖方法时，应保持父方法的 nullability 契约；若需要放宽或收紧，必须有明确理由和测试。

```java
@NullMarked
package com.example.order;

import org.jspecify.annotations.NullMarked;
```

### 5.6 异常

- 抛出异常表达失败，不通过返回魔法值或布尔值掩盖错误。
- 参数错误使用 `IllegalArgumentException`，状态错误使用 `IllegalStateException`。
- 业务异常应封装领域语义，并保留原始异常 cause。
- 禁止捕获 `Exception` 或 `Throwable` 后静默忽略；禁止空 `catch`。
- 禁止把内部异常堆栈直接返回给客户端。
- 资源释放 `MUST` 使用 try-with-resources。
- 异常消息应说明“哪个对象、违反了哪个条件”，但 `MUST NOT` 包含密码、令牌、密钥或完整敏感数据。

### 5.7 日志

- 生产代码 `MUST NOT` 使用 `System.out`、`System.err` 或 `printStackTrace()`。
- 使用 SLF4J，并通过参数化占位符记录日志。
- 日志级别应表达严重程度：`ERROR` 表示需要处理的事件，`WARN` 表示异常但可恢复，`INFO` 表示关键业务状态，`DEBUG` 用于诊断。
- 禁止在紧凑循环中逐条打印日志。
- 禁止记录密码、会话令牌、私钥、完整身份证号、银行卡号等敏感信息；必要时脱敏。
- 日志应包含可用于关联的标识，如 `orderId`、`traceId`，但不要把高基数数据放入指标标签。

### 5.8 Javadoc 与注释

- 公共 API、复杂领域规则、并发不变量和非显然算法 `MUST` 编写 Javadoc 或注释。
- Javadoc 首句使用祈使句，例如 “Return the active order”。
- 使用 `{@code ...}` 包裹代码、属性名和 `null`。
- 多段落描述使用 `<p>`。
- 注释解释“为什么”，不要重复代码已经表达的“做什么”。
- `TODO`、`FIXME` 应关联工单或问题编号，并说明后果。
- `@since` 用于公共库 API；内部业务代码可按项目约定省略。废弃 API 必须使用 `@Deprecated` 并在 Javadoc 中说明替代方案。

## 6. Spring 开发规范

### 6.1 依赖注入与 Bean

- 依赖 `MUST` 通过构造器注入。
- 禁止字段注入，包括 `@Autowired` 字段。
- 单个构造器可省略 `@Autowired`；多构造器场景必须明确标注或提供工厂方法。
- Spring Bean 默认单例，`MUST NOT` 在单例 Bean 中保存请求级或用户级可变状态。
- Bean 应保持无状态或将状态封装在合适的 scope、数据库或缓存中。
- 禁止循环依赖；出现循环依赖通常说明边界划分或职责设计有问题。

### 6.2 分层与职责

- Controller 负责协议适配、参数绑定、鉴权入口和响应映射，不承载复杂业务规则。
- Application Service 负责用例编排和事务边界。
- Domain Service 或领域对象负责业务规则与不变量。
- Repository 负责数据访问细节，不向上暴露 ORM 实现。
- DTO、领域对象和持久化实体 `SHOULD` 分离，避免框架注解污染核心模型。
- 简单 CRUD 不必强行引入复杂领域模型；复杂规则应优先封装在领域对象或领域服务中。

### 6.3 事务

- `@Transactional` 应放在 Service 或应用层方法上，不放在 Controller 或 Repository 的每个方法上。
- 事务范围应尽可能短，`MUST NOT` 在事务中执行远程调用、长耗时计算或用户交互。
- 默认回滚规则之外，必须明确受检异常是否需要回滚。
- 禁止在事务方法内部捕获异常后不抛出，导致提交部分成功的数据。
- 注意 Spring AOP 的自调用失效：同类内部方法调用不会再次经过事务代理。
- 并发更新 `SHOULD` 使用乐观锁、版本号或明确的冲突处理策略。

### 6.4 配置属性

- 配置项 `MUST` 使用 `@ConfigurationProperties` 绑定，并通过 Bean Validation 校验。
- 配置类 `SHOULD` 使用不可变记录或构造器绑定。
- 配置字段的 Javadoc 会进入配置元数据，应使用纯文本描述默认值、单位和约束。
- 禁止散落读取 `Environment`、`System.getProperty` 或环境变量。

### 6.5 Web 与 API

- 请求 DTO 必须进行参数校验，并返回稳定的错误结构。
- 禁止把 JPA 实体直接作为公开 API 响应，避免懒加载、数据泄露和协议耦合。
- REST API 应使用正确的 HTTP 状态码、幂等语义和分页约定。
- 列表接口必须有分页或明确的上限。
- 全局异常处理 `SHOULD` 使用 `@RestControllerAdvice`，统一错误码和追踪标识。
- 文件上传必须限制大小、类型、数量和存储路径。
- Actuator 端点 `MUST` 最小化暴露，并配置适当的认证与授权。

### 6.6 异步与调度

- 异步任务必须使用受控线程池，禁止每次请求创建新线程。
- 线程池必须有界队列、明确拒绝策略、超时和监控指标。
- `@Async`、`@Scheduled` 方法必须可重入或具备幂等保护。
- 分布式调度必须处理重复执行、节点故障和任务滞留。
- 异步上下文中的安全认证、事务和 MDC 不会自动传播，必须显式处理。

### 6.7 Spring Boot 4.x 专项

- 优先使用 `spring-boot-starter-webmvc`、`spring-boot-starter-jackson`、`spring-boot-starter-jdbc` 等模块化 starter，避免依赖经典 starter 暴露的传递类路径。
- 测试依赖使用对应的 `spring-boot-starter-<technology>-test`；不要只依赖通用 `spring-boot-starter-test` 来替代技术测试 starter。
- 部署基线为 Servlet 6.1；Spring Boot 4.0 不再支持 Undertow，默认选择 Tomcat 或 Jetty。
- 升级期间可使用 `spring-boot-properties-migrator` 识别配置变化，但迁移完成后必须移除。
- 禁止继续调用 Spring Boot 3.x 中已废弃并在 4.x 移除的类、方法和配置属性。

## 7. DDD、COLA、CQRS 与充血模型

### 7.1 适用边界

- DDD 适用于业务规则复杂、不变量多、生命周期长、需要跨角色协作的系统。
- 简单 CRUD、低规则密度、短生命周期系统应优先使用清晰的分层与事务脚本，不应为“架构先进”强行 DDD。
- 是否采用 DDD、COLA、CQRS 或独立读写模型，必须通过简要架构决策记录说明收益、成本、一致性要求和退出条件。
- 架构模式应作用于合适的 Bounded Context，不应机械地覆盖整个系统。

### 7.2 DDD 战略设计

- 使用 Bounded Context 划分业务边界，避免一个模型承担所有业务含义。
- 建立统一语言（Ubiquitous Language），代码、测试、文档和业务讨论应使用同一术语。
- Context 之间通过明确的 API、事件或适配层协作，不共享 JPA 实体、数据库表结构等内部模型。
- 跨 Context 的数据一致性必须明确采用强一致、最终一致或 Saga 等方案，不允许隐含耦合。
- 核心域、支撑域和通用域应区别投入；不要把相同复杂度套用到所有模块。

### 7.3 DDD 战术设计

- 聚合（Aggregate）是一致性边界；聚合根（Aggregate Root）是外部访问和持久化的唯一入口。
- 事务边界 `SHOULD` 与聚合边界一致；跨聚合修改通过领域事件、应用服务编排或 Saga 处理。
- 跨聚合引用优先使用 ID 或值对象，不直接持有另一个聚合的对象引用。
- 实体表达身份与生命周期；值对象表达无身份的概念，应保持不可变并可比较。
- Repository 或 Gateway 面向聚合根提供集合式访问，不暴露 ORM、SQL 或框架细节。
- 领域服务只承载无法自然归属实体或值对象的规则；不要把本应属于聚合的行为搬到 Service。
- 领域事件表达“已经发生的事实”，命令表达“希望系统做什么”，二者不得混用。

### 7.4 充血模型

- 复杂业务领域 `SHOULD` 采用充血模型：实体和值对象拥有业务行为、校验能力和不变量保护。
- 创建、状态流转、金额计算、权限判断和业务约束应尽量由领域对象完成，而不是散落在 Controller 或工具类。
- Application Service 负责用例编排、事务和领域事件发布，不承载所有业务规则。
- 禁止“贫血模型 + 超级 Service”：实体只有 getter/setter，所有规则集中在一个巨型服务中。
- 领域层 `MUST NOT` 依赖 Spring、JPA、Jackson、Servlet 或消息中间件；框架装配发生在应用层和基础设施层。
- 简单模块可以使用轻量模型，但必须保持规则内聚，不能以“DDD”为名增加无价值层次。

### 7.5 COLA 分层

COLA 可作为 DDD 的一种应用架构落地方式，但不是强制模板。模块化单体可以先按包划分，确认边界稳定后再拆分为 Maven/Gradle 模块。

| 层 | 职责 | 常见类型 |
|---|---|---|
| Adapter | 接入请求、消息、定时任务并完成协议转换 | Controller、Consumer、Scheduler |
| App | 用例编排、事务边界、命令与查询执行 | ServiceImpl、CmdExe、QryExe |
| Domain | 业务模型、规则、端口与领域事件 | Entity、ValueObject、Gateway、DomainEvent |
| Infrastructure | 实现领域端口，隔离数据库、RPC、缓存等技术 | GatewayImpl、Mapper、Convertor |
| Client | 对外 API 与 DTO 契约，不包含实现 | ServiceI、Cmd、Qry、CO |

依赖方向必须满足：

```text
Adapter → App → Domain ← Infrastructure
              ↘
               Client
```

- Domain 不得依赖 App、Adapter、Infrastructure 或 Client。
- Infrastructure 通过实现 Domain 定义的 Gateway/Repository 端口接入，Domain 不导入 ORM 或第三方客户端。
- Client 只定义稳定契约；变更命令、查询和客户端对象时需评估兼容性。
- COLA 常见命名：`*Cmd`、`*Qry`、`*CmdExe`、`*QryExe`、`*CO`、`*DO`、`*Gateway`、`*GatewayImpl`、`*Convertor`。
- 转换器负责 DO、领域模型、DTO/CO 之间的映射，禁止把转换逻辑散落在 Controller。

### 7.6 CQRS

CQRS 将命令模型和查询模型分离，适用于读写复杂度差异明显、查询需要独立优化或读写负载需要独立伸缩的场景。它会增加模型、同步和一致性成本，不应作为所有项目的默认架构。

- 命令（Command）表达业务意图，经过校验后修改聚合或发布事件，通常返回聚合 ID、状态或必要结果。
- 查询（Query）返回读取模型，不修改领域状态；查询执行器应使用只读事务或明确的读库权限。
- 命令模型和查询模型可以共享数据库，也可以使用独立读模型；是否分库分表必须由性能、一致性或团队边界驱动。
- CQRS 不等于 Event Sourcing；命令侧可以继续使用关系数据库和 ORM。
- 采用最终一致时，必须在 API、文档和监控中明确一致性窗口、重试、补偿和对账机制。
- 跨系统发布领域事件 `SHOULD` 使用 Transactional Outbox 或等价可靠投递机制，避免数据库提交成功但事件丢失。
- 禁止把 CQRS 简化为“所有 Service 拆成两个方法”；只有模型、存储或扩展边界确实不同才有价值。

### 7.7 测试与架构约束

- 领域模型测试不得启动 Spring 容器，应直接验证业务行为、不变量和状态转换。
- 应用层测试验证命令编排、事务边界、权限和事件发布；查询测试验证读模型与过滤、分页、排序语义。
- 基础设施集成测试使用 Testcontainers 验证 Gateway、Repository、消息和数据库转换。
- 依赖方向、包边界、命名和禁用依赖 `SHOULD` 使用 ArchUnit 或等效架构测试固化。
- CQRS 系统必须验证命令提交、读模型更新、重复事件、乱序事件和最终一致窗口。

### 7.8 常见反模式

- **DDD Cargo Cult**：没有领域复杂度却引入完整战术模式，导致代码量膨胀。
- **God Aggregate**：单个聚合包含过多职责和巨型对象图，应重新划分一致性边界。
- **Anemic Domain + Fat Service**：复杂规则全部堆在应用服务，领域模型失去表达力。
- **CQRS Everywhere**：所有模块强制拆分命令和查询，增加同步与维护成本。
- **Event Soup**：领域事件过多、链路过长、顺序和失败不可控。
- **Distributed Monolith**：按 DDD 边界拆分为服务，但仍然共享数据库、同步调用和统一发布周期。
- **Leaky COLA**：Domain 导入 JPA/Jackson，Controller 直接访问 Mapper，Client 暴露内部实体。

## 8. 设计原则与设计模式

### 8.1 设计原则

- **SOLID**：单一职责、开闭原则、里氏替换、接口隔离、依赖倒置。
- **KISS**：优先简单、直接、可验证的方案。
- **YAGNI**：只实现当前需求，不为假想未来构建抽象。
- **DRY**：重复的是“知识”和“业务规则”，不是偶然相似的代码。
- **高内聚、低耦合**：把一起变化的东西放在一起，把变化点隔离在稳定接口之后。
- **领域与技术复杂度分离**：业务规则沉淀在领域模型，技术实现隔离在应用层与基础设施层。
- **依赖倒置**：业务层依赖抽象，基础设施实现细节。
- **最小惊讶**：API 的名称、行为、异常和副作用应符合调用者直觉。

### 8.2 模式选择规则

设计模式是解决重复设计问题的工具，不是代码质量的证明。使用前必须回答：

1. 当前代码中反复出现的变化是什么？
2. 不使用模式会带来什么具体问题？
3. 模式引入的间接层是否值得？
4. 是否有更简单的函数、记录类、策略映射或组合方式？

如果答案只是“这样更高级”“Spring 可能这么写”，则不要使用该模式。

### 8.3 常用模式与适用场景

| 模式 | 适用场景 | 主要收益 | 常见误用 |
|---|---|---|---|
| Strategy | 同一算法存在多种可替换实现 | 消除条件分支，支持运行时选择 | 为两三个简单分支引入大量接口 |
| Factory | 对象创建逻辑复杂或需要按类型选择 | 集中创建规则，隐藏构造细节 | 把所有 `new` 都封装成工厂 |
| Template Method | 算法骨架稳定，步骤允许变化 | 复用流程，约束步骤 | 继承层级过深，模板方法难以理解 |
| Decorator | 动态叠加职责，如缓存、重试、限流 | 组合式扩展，避免类爆炸 | 叠加过多导致调用链难以排查 |
| Adapter | 适配外部接口或遗留系统 | 隔离外部协议和模型 | 在适配层写业务规则 |
| Facade | 为复杂子系统提供简单入口 | 降低调用方复杂度 | 变成无所不管的上帝类 |
| Observer | 一对多事件通知 | 解耦发布者与订阅者 | 事件链过长、顺序和失败不可控 |
| Command | 封装请求、支持队列或撤销 | 参数化操作，便于重放 | 简单同步调用也引入命令对象 |
| Chain of Responsibility | 多个处理器按顺序尝试 | 分离校验、过滤和处理步骤 | 链路过长、处理器顺序隐式 |
| State | 行为随状态明显变化 | 用类型表达状态与转换 | 状态很少变化却引入完整状态机 |
| Builder | 构造参数多且存在可选组合 | 提高可读性，保证不变量 | 为简单 DTO 生成大量模板代码 |
| Repository | 隔离持久化技术与领域模型 | 领域层不依赖 ORM | 每个实体都机械创建一层 Repository |

### 8.4 反模式

以下模式应谨慎使用或禁止：

- **God Class**：一个类承担过多职责，应拆分为高内聚类型。
- **Pattern Mania**：为用模式而用模式，优先删除抽象。
- **Static Everywhere**：静态可变状态难以测试、替换和并发控制。
- **Service Locator**：隐藏依赖关系，优先使用构造器注入。
- **Setter Injection**：无法表达必需依赖，容易构造不完整对象。
- **Circular Dependency**：说明模块边界或职责划分有问题。
- **Over-Abstraction**：只有一种实现、没有变化点的接口通常没有价值。
- **Anemic Domain with Distributed Logic**：简单系统可以接受贫血模型，但复杂规则不应散落在 Controller、Service 和工具类中。
- **Catch and Swallow**：隐藏失败，导致数据不一致和不可诊断。
- **Boolean Control Flow Everywhere**：过多布尔参数和标志位应改为枚举、选项对象或拆分方法。
- **Microservice Prematurity**：没有独立伸缩、发布或团队边界需求时，不要过早拆服务。
- **DDD Cargo Cult**：没有真实领域复杂度却引入完整 DDD 战术模式。
- **CQRS Everywhere**：所有模块强制拆分命令和查询，增加同步与维护成本。
- **Event Soup**：领域事件过多、链路过长、顺序和失败不可控。

## 9. 性能与资源管理

### 9.1 性能工作流程

性能优化必须遵循以下顺序：

1. 定义可测量目标：吞吐量、P95/P99 延迟、错误率、CPU、内存、GC、连接数。
2. 使用真实或接近真实的数据与负载复现问题。
3. 使用 JFR、async-profiler、VisualVM 或 APM 定位瓶颈。
4. 提出假设，一次只改变一个主要因素。
5. 用基准测试或负载测试验证收益与回归。
6. 记录测试环境、数据规模、工具版本和结论。

微基准 `MUST` 使用 JMH 或等效工具，并注意预热、forks、死代码消除和测量误差。禁止用 `System.nanoTime()` 在普通测试中得出不可靠的性能结论。

### 9.2 数据库与 ORM

- 禁止 N+1 查询；使用 fetch join、批量加载或明确的查询计划。
- 列表查询必须分页，并限制最大页大小。
- 只查询需要的列，避免无选择的 `SELECT *` 和大对象加载。
- 批量写入、批量读取和流式处理必须根据数据规模选择，避免一次加载全部数据。
- 索引必须基于真实查询模式，联合索引注意最左前缀和选择性。
- 事务应短小，禁止在事务中执行慢查询、远程调用或大批量内存计算。
- 连接池必须有上限、获取超时和监控；禁止无上限创建连接。
- 缓存与数据库的一致性策略必须明确，包括失效、穿透、击穿和雪崩的应对。

### 9.3 集合、字符串与内存

- 根据数据规模选择集合，避免在 `List` 中频繁执行 `contains`。
- 大文件、大结果集和导出任务必须使用流式处理或分块处理。
- 避免在内存中构造超大 JSON、XML 或字符串。
- 禁止无意义的对象复制和过度装箱。
- `ThreadLocal` 必须清理，尤其是在线程池环境中。
- 类加载器、监听器、缓存和连接等资源必须正确关闭，避免内存泄漏。
- 不要依赖 `finalize()` 做资源清理。

### 9.4 I/O、HTTP 与远程调用

- 所有网络调用必须设置连接超时、读取超时和总体超时。
- HTTP 客户端、数据库连接和线程池必须复用，禁止每次调用创建。
- 重试必须有限次、指数退避并加入抖动；只对幂等操作自动重试。
- 重试必须与熔断、限流和舱壁隔离配合，避免放大故障。
- 大请求和响应必须限制大小。
- 文件、流和网络资源必须使用 try-with-resources。
- 同步阻塞调用不应占用事件循环或少量关键线程。

### 9.5 并发

- 优先使用不可变对象和线程安全集合，减少共享可变状态。
- 线程池必须有界队列、合理大小、拒绝策略和指标。
- 禁止在并发场景中使用 `SimpleDateFormat` 等非线程安全类型；共享 `Random` 应考虑竞争，或使用 `ThreadLocalRandom`。
- `ConcurrentHashMap` 的复合操作需要根据语义选择原子方法或同步。
- `CompletableFuture` 必须处理异常、超时和执行器，避免线程泄漏。
- 并行流只用于可证明受益的 CPU 密集型场景，并考虑公共线程池争用。
- 锁范围应尽可能小，禁止在锁内执行 I/O 或远程调用。

### 9.6 缓存

- 缓存键必须包含所有影响结果的维度，并限制键的长度和数量。
- 缓存必须有 TTL 或明确的失效机制。
- 热点键必须考虑请求合并、互斥重建或逻辑过期，防止击穿。
- 缓存值必须是不可变对象或防御性拷贝。
- 缓存命中率、大小、加载延迟和错误率必须可观测。
- 不要把缓存作为正确性依赖，除非已经设计并验证一致性方案。

## 10. 安全编码

安全是代码质量的一部分。所有新增或修改的代码都必须考虑以下威胁面。

### 10.1 输入校验与输出编码

- 所有外部输入都必须校验：请求参数、Header、Cookie、文件、消息、配置和环境变量。
- 校验必须在服务端执行；前端校验只用于改善体验。
- 使用白名单校验类型、长度、范围、格式和枚举值。
- 输出必须根据上下文编码，防止 XSS、SQL 注入、命令注入和日志注入。
- 错误消息可以返回给用户，但 `MUST NOT` 泄露堆栈、SQL、文件路径或内部架构。

### 10.2 认证、授权与多租户

- 默认拒绝，显式授权。
- 每个接口都必须同时验证“是否认证”和“是否有权访问该对象”。
- 必须防止 IDOR/BOLA：不能只校验资源 ID 存在，还要校验资源归属和租户边界。
- 权限判断应集中在方法安全或明确的授权服务中，避免散落 `if`。
- 管理接口、内部端点和 Actuator 必须单独保护。
- 认证令牌必须有明确过期、撤销和刷新策略。

### 10.3 Web 安全

- 使用框架默认的 CSRF 防护；基于 Cookie 的认证必须评估 SameSite、CSRF token 和 Origin 校验。
- CORS 必须使用明确来源白名单，禁止在生产环境使用 `*` 与凭据组合。
- 响应应设置安全头，如 `Content-Security-Policy`、`X-Content-Type-Options`、`Referrer-Policy` 和 HSTS。
- Cookie 必须设置 `Secure`、`HttpOnly` 和适当的 `SameSite`。
- 防止批量赋值：请求 DTO 只允许绑定必要字段。
- API 必须有限流、请求大小限制和必要的防重放策略。

### 10.4 SQL 与持久化安全

- 禁止字符串拼接 SQL。
- 动态排序、表名和列名必须使用白名单映射，不能直接接受用户输入。
- 使用参数化查询或 ORM 参数绑定。
- 最小权限数据库账号，生产账号不应拥有 DDL 或管理权限。
- 敏感字段应加密或脱敏，并限制查询和导出权限。

### 10.5 SSRF 与出站请求

- 用户可控 URL 必须经过协议、主机、端口、IP 和重定向校验。
- 必须阻止访问云元数据地址、内网地址和本地回环地址，除非业务明确需要并单独授权。
- DNS 解析后应再次校验目标 IP，防止 rebinding。
- 重定向必须逐跳校验，不能只校验初始 URL。
- 出站请求必须有超时、大小限制和网络层 egress 策略。

### 10.6 文件与路径安全

- 用户上传文件必须限制大小、类型、数量和扩展名，并验证真实内容。
- 文件名不能直接作为服务器路径；使用生成名称并隔离存储。
- 路径解析必须防止 `../`、符号链接和绝对路径穿越。
- 上传文件不得放在可执行目录或直接对外静态目录。
- 下载文件必须验证访问权限，并设置安全的内容类型和 `Content-Disposition`。

### 10.7 反序列化与 XML

- 禁止 Java 原生序列化传输不可信数据。
- JSON 多态类型必须使用 allowlist，禁止全局开启不安全的 default typing。
- XML 解析必须禁用 DTD 和外部实体，防止 XXE。
- YAML、模板和表达式解析必须限制能力，禁止执行任意代码。

### 10.8 命令、模板与加密

- 禁止把用户输入拼接到 shell 命令；使用参数数组和进程 API。
- 模板引擎必须启用自动转义，并区分 HTML、JavaScript、CSS 和 URL 上下文。
- 禁止自研加密算法和随机数生成器。
- 密码使用 Argon2、bcrypt 或 scrypt，并设置合适成本。
- 敏感数据加密使用经过审查的算法和模式，如 AES-GCM。
- 密钥必须来自密钥管理系统或环境密钥，不得写入代码、配置仓库或日志。

### 10.9 依赖与供应链安全

- 依赖必须固定版本，定期升级并审查来源。
- 使用 SCA 工具扫描已知漏洞、许可证和传递依赖。
- 禁止使用停止维护且存在高风险漏洞的组件，除非有补偿控制和迁移计划。
- 构建产物应生成 SBOM，并进行签名或完整性校验。
- 生产镜像使用最小基础镜像、非 root 用户和只读文件系统。

### 10.10 日志与敏感数据

- 禁止记录密码、令牌、私钥、完整支付信息和完整身份凭证。
- 日志、异常、指标和 trace 中的敏感字段必须脱敏。
- 调试日志也不能绕过敏感数据规则。
- 数据导出、审计和访问控制必须符合最小权限原则。

## 11. 渗透测试与安全验证

本章节仅适用于获得明确书面授权的测试环境、范围和规则。禁止对未授权系统进行扫描、利用或数据访问。

### 11.1 授权与规则

测试前必须确认：

- 目标系统、域名、IP、接口和环境范围。
- 测试时间窗口、允许的测试强度和禁止动作。
- 数据处理、证据保存和报告传递方式。
- 紧急联系人、停止条件和事故处理流程。
- 第三方云服务、支付、短信等外部依赖是否在授权范围内。

### 11.2 威胁建模

新增功能或架构变更前，`SHOULD` 进行简要威胁建模：

- 资产是什么？攻击者想获得什么？
- 入口在哪里？请求、消息、文件、任务、管理接口？
- 信任边界在哪里？用户、服务、数据库、第三方？
- 可能遭受 STRIDE 中的哪类威胁？
- 现有控制是否足够？如何验证？

### 11.3 自动化安全检查

CI 中应逐步引入：

- SAST：静态代码安全扫描。
- SCA：依赖漏洞与许可证扫描。
- Secret Scanning：密钥与令牌泄露扫描。
- IaC/Container Scanning：Kubernetes、Dockerfile、镜像漏洞扫描。
- DAST：对运行中的测试环境进行 Web/API 动态扫描。
- API Schema 检查：OpenAPI 契约、认证声明和敏感字段暴露。
- 授权矩阵测试：角色、资源归属、租户边界和负向用例。

安全门禁应阻止 Critical/High 风险进入生产；例外必须有责任人、补偿控制和过期时间。

### 11.4 手工安全验证重点

授权测试应重点验证：

- 认证绕过、会话固定、令牌泄露和撤销。
- 水平越权、垂直越权、多租户隔离和 IDOR/BOLA。
- SQL 注入、XSS、CSRF、SSRF、XXE、命令注入和路径穿越。
- 批量赋值、过度数据暴露和错误信息泄露。
- 限流绕过、资源耗尽、重放和竞态条件。
- 文件上传、下载和存储隔离。
- 第三方回调、Webhook 签名校验和重放防护。
- 日志、trace、指标和错误页中的敏感信息。

### 11.5 工具与证据

可使用经过团队审查的工具，例如 OWASP ZAP、Burp Suite、Trivy、Syft、Grype、GitLeaks、Semgrep、OWASP Dependency-Check 等。工具输出必须经过人工确认，避免误报和无效告警。

渗透测试报告应包含：范围、方法、证据、影响、复现条件、修复建议、责任人和复测结果。报告与证据属于敏感数据，必须限制访问并安全保存。

## 12. 可观测性与运维

- 日志、指标、trace 必须共享 `traceId` 或等价关联标识。
- 指标标签必须低基数，禁止把用户 ID、订单 ID、URL 路径等高基数值作为标签。
- 核心业务应有成功、失败、延迟和饱和度的指标。
- 健康检查应反映真实依赖状态，但不要泄露敏感细节。
- Actuator 端点必须最小化暴露，并限制网络和权限。
- 告警应面向影响和可操作行为，避免告警风暴。
- 批处理和异步任务必须记录开始、结束、失败、重试和处理数量。
- 发布、配置变更和数据库迁移应可审计。

## 13. 测试规范

### 13.1 工具与框架

- 单元测试 `MUST` 使用 JUnit 5。
- 断言 `MUST` 使用 AssertJ，优先使用专用断言。
- Mock 和 spy `SHOULD` 使用 Mockito；默认使用 `when(...).thenReturn(...)` 风格，现有 BDDMockito 可保留。
- 时间、随机数和外部系统必须可控制；单元测试不得依赖真实时间和网络，集成测试应使用可控或隔离的依赖。
- 需要数据库、消息队列或 Kafka 的集成测试 `SHOULD` 使用 Testcontainers。

### 13.2 测试分层

- **单元测试**：验证领域规则、算法和边界条件，不启动 Spring 容器。
- **切片测试**：使用 `@WebMvcTest`、`@DataJpaTest` 等验证特定层。
- **集成测试**：验证组件组合、数据库、消息和配置。
- **领域测试**：直接验证聚合、值对象、规则和状态转换，不启动 Spring。
- **架构测试**：使用 ArchUnit 验证依赖方向、包边界、命名和禁用依赖。
- **契约测试**：验证服务间 API 或事件兼容性。
- **端到端测试**：覆盖关键用户旅程，数量应有限且稳定。

### 13.3 测试质量

- 测试名称应描述行为：`<method>[when<condition>]<expectation>`。
- 使用 Arrange-Act-Assert 或 Given-When-Then 组织测试。
- 每个测试验证一个可观察行为，避免巨型测试。
- 必须覆盖正常路径、边界值、空值、异常、并发和权限负向用例。
- 禁止使用固定 `sleep` 等待异步结果；使用 Awaitility 或可控执行器。
- 不要过度验证 Mockito 交互；交互本身不是业务行为。
- 测试数据必须明确、最小且可重复。
- 关键安全与金额逻辑 `SHOULD` 增加变异测试或性质测试。
- CQRS 与事件驱动代码必须覆盖重复、乱序、延迟、失败重试和最终一致窗口。

### 13.4 测试示例

```java
@Test
void findWhenOrderDoesNotExistThrowsException() {
	OrderRepository repository = mock(OrderRepository.class);
	when(repository.findById(42L)).thenReturn(Optional.empty());
	OrderService service = new OrderService(repository);

	assertThatThrownBy(() -> service.find(42L))
			.isInstanceOf(OrderNotFoundException.class)
			.hasMessageContaining("42");
}
```

## 14. 工程质量与 CI

### 14.1 本地验证

提交前至少运行与改动相关的：

- 编译或构建。
- 格式化检查。
- Checkstyle 或等效代码规范检查。
- 单元测试和受影响的集成测试。
- 静态分析：SpotBugs、PMD、Error Prone、NullAway 等。
- 安全扫描：依赖漏洞、密钥泄露、镜像或 IaC 扫描。
- API 契约或配置元数据检查（如适用）。

示例命令按项目实际构建工具选择：

```text
Maven: ./mvnw verify
Gradle: ./gradlew check
格式化: ./mvnw spring-javaformat:apply 或 ./gradlew format
测试: ./mvnw test 或 ./gradlew test
安全扫描: 使用项目配置的 SCA/SAST/Secret 扫描任务
```

### 14.2 CI 门禁

CI 应阻止以下问题合并：

- 编译失败、测试失败、格式或规范检查失败。
- 新增 Critical/High 安全漏洞且无有效例外。
- 密钥或敏感信息进入仓库。
- 公共 API 发生未声明的破坏性变更。
- 关键模块覆盖率显著下降或关键路径缺少测试。
- 构建产物无法复现或依赖来源不可信。
- 领域层依赖方向、模块边界或命名规则被架构测试判定为违规。

### 14.3 Definition of Done

一项改动只有满足以下条件才算完成：

- [ ] 需求和行为边界清晰，修改范围最小。
- [ ] 代码符合本规范和项目既有风格。
- [ ] 公司规范版本已确认，相关例外在有效期内。
- [ ] 新增或修改的行为有自动化测试。
- [ ] 相关测试、格式检查和静态分析通过。
- [ ] 安全影响已评估，敏感数据和权限边界已处理。
- [ ] 性能影响已评估；涉及热点路径时有测量或合理说明。
- [ ] 架构边界与依赖方向通过测试；涉及 CQRS 时已验证一致性方案。
- [ ] 日志、指标、trace 和错误处理可支持运维。
- [ ] 文档、配置示例和迁移说明已按需更新。
- [ ] 没有无关格式化、调试代码、密钥或临时文件。
- [ ] 最终差异已经人工审查。

## 15. 代码审查清单

审查者应重点检查：

- 代码是否比修改前更易读，还是更抽象。
- 职责、依赖和事务边界是否清晰。
- DDD、COLA、CQRS 是否有实际收益，聚合边界和依赖方向是否清晰。
- 空值、异常、并发和资源生命周期是否明确。
- 是否有 N+1、无界集合、无超时调用和无界线程池。
- 是否有越权、注入、SSRF、路径穿越、敏感信息泄露。
- 测试是否验证行为，是否覆盖失败和边界路径。
- 日志和指标是否足够且没有敏感数据。
- 是否引入不必要的依赖、模式或配置。
- 是否只修改了需要的代码，没有无关重构。
- 是否使用公司统一模板和依赖基线，例外是否有效且未过期。

## 16. 公司级例外申请模板

```text
例外编号：
申请项目/团队：
规范版本与规则条款：
例外范围：
申请原因：
业务或技术约束：
风险评估：
补偿控制：
迁移或整改计划：
责任人：
审批人：
生效日期：
过期时间：
复核日期：
跟踪工单：
```

## 17. 参考资料

- Spring Framework Contributing：<https://github.com/spring-projects/spring-framework/blob/main/CONTRIBUTING.md>
- Spring Framework Checkstyle：<https://github.com/spring-projects/spring-framework/blob/main/src/checkstyle/checkstyle.xml>
- Spring Boot Team Practices：<https://github.com/spring-projects/spring-boot/wiki/Team-Practices>
- spring-javaformat：<https://github.com/spring-projects/spring-javaformat>
- Spring Boot 4.0 Migration Guide：<https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide>
- Alibaba COLA：<https://github.com/alibaba/COLA>
- Martin Fowler on CQRS：<https://martinfowler.com/bliki/CQRS.html>
- Domain-Driven Design Reference：<https://domainlanguage.com/ddd/reference/>
- JSpecify：<https://jspecify.dev/>
- OWASP ASVS：<https://owasp.org/www-project-application-security-verification-standard/>
- OWASP Top 10：<https://owasp.org/www-project-top-ten/>
- OWASP Cheat Sheet Series：<https://cheatsheetseries.owasp.org/>
