# 可选模块的安装、验收和卸载

## 运行方式

核心的 System POM 和常规 `java -jar` 不含这些业务模块。扩展装入同一个 JVM，与 System 共用数据源和 Spring 事务。仅允许运维审核过、与宿主 ABI 兼容的构建。加载目录可执行任意 Java 代码，禁止指向可由用户上传内容的目录。每次构建输出到新目录，核验摘要后只读挂载，切换实例需要重启。

从根目录执行完整构建，以下以 PowerShell 装配流程和报表为例。先按部署环境配置好与 System 相同的 Nacos、数据库、认证和密钥。无须给 Auth、BFF、Gateway 增加任何业务 JAR。

```powershell
mvn -B -ntp clean verify "-Dlucidx.testcontainers=true"
New-Item -ItemType Directory -Force ./.tmp | Out-Null
python lucidx-deploy/scripts/prepare_extensions.py --output ./.tmp/optional-v1 workflow report

$hostJar = Get-ChildItem lucidx-services/lucidx-system/target/lucidx-system-*.jar -File
$plugins = (Resolve-Path ./.tmp/optional-v1).Path
java "-Dloader.path=$plugins" "-Dlucidx.extensions.workflow.enabled=true" `
  "-Dlucidx.extensions.report.enabled=true" -cp $hostJar.FullName `
  org.springframework.boot.loader.launch.PropertiesLauncher
```

命令使用 [Spring Boot PropertiesLauncher](https://docs.spring.io/spring-boot/specification/executable-jar/property-launcher.html)。装配脚本只接受选定模块、公共支持和审核过的运行库，不复制宿主已有的 Spring 核心包。构建目录必须来自同一次干净构建，不能混用不同版本的 jar。不要向既有目录覆盖写入。发布时还需按本次物料清单逐个核验摘要。

| 模块 | 独立开关，默认关闭 | Flyway 历史表 | 首次迁移 | 资源编号范围 |
| --- | --- | --- | --- | --- |
| workflow | `lucidx.extensions.workflow.enabled` | `flyway_history_workflow` | V110000、V110000_1 | 110000–110099 |
| report | `lucidx.extensions.report.enabled` | `flyway_history_report` | V120000 | 120000–120099 |
| rule | `lucidx.extensions.rule.enabled` | `flyway_history_rule` | V130000 | 130000–130099 |
| integration | `lucidx.extensions.integration.enabled` | `flyway_history_integration` | V140000、V140000_1 | 140000–140099 |

先完成核心 V10 或更新版本。初装只给新的扩展历史表建版本 0 基线。脚本从 `lucidx-deploy/sql/migration/<模块>/`、`seed/<模块>/` 打入各自的 `db/extensions/<模块>/`。迁移只能追加，独立升级时同一模块必须携带完整历史及其可重复种子。先在备份恢复库验证，核对数据库版本、脚本摘要和升级后快照，再灰度。所有提供某租户流量的 System 副本必须安装相同模块并使用同一开关。迁移时不要让新旧版本同时处理新功能请求。

## 阶段 D 企业扩展契约（默认关闭）

阶段 D 只交付纯 Java SPI、ADR、功能开关矩阵和试点验收清单，不实现 MFA、SCIM、LDAP/SAML、计量账单或 SCHEMA/DATASOURCE 适配器，也不新增 Flyway 迁移。

| 能力 | SPI / 契约 | 保留开关 | 默认值 | ADR |
| --- | --- | --- | --- | --- |
| 租户 IdP | `lucidx-identity-spi` | `lucidx.extensions.identity.tenant-idp.enabled` | `false` | [ADR-0001](../adr/ADR-0001-tenant-identity-provider-extension.md) |
| MFA | `lucidx-identity-spi` | `lucidx.extensions.identity.mfa.enabled` | `false` | [ADR-0002](../adr/ADR-0002-mfa-extension.md) |
| SCIM | `lucidx-identity-spi` | `lucidx.extensions.identity.scim.enabled` | `false` | [ADR-0003](../adr/ADR-0003-scim-extension.md) |
| LDAP | `lucidx-identity-spi` | `lucidx.extensions.identity.ldap.enabled` | `false` | [ADR-0004](../adr/ADR-0004-ldap-saml-federation-extension.md) |
| SAML | `lucidx-identity-spi` | `lucidx.extensions.identity.saml.enabled` | `false` | [ADR-0004](../adr/ADR-0004-ldap-saml-federation-extension.md) |
| 计量 | `lucidx-metering-spi` | `lucidx.extensions.metering.enabled` | `false` | [ADR-0005](../adr/ADR-0005-metering-billing-boundary.md) |
| 账单只读 | `lucidx-metering-spi` | `lucidx.extensions.billing.enabled` | `false` | [ADR-0005](../adr/ADR-0005-metering-billing-boundary.md) |
| SCHEMA 隔离 | `TenantDescriptor` / `IsolationStrategyRegistry` | `lucidx.tenant.isolation.schema.enabled` | `false` | [ADR-0006](../adr/ADR-0006-isolation-strategy-extension.md) |
| DATASOURCE 隔离 | `TenantDescriptor` / `IsolationStrategyRegistry` | `lucidx.tenant.isolation.datasource.enabled` | `false` | [ADR-0006](../adr/ADR-0006-isolation-strategy-extension.md) |

这些开关名称当前仅作为后续扩展的保留契约，没有运行装配。适配器未实现或配置不完整时，开启对应开关必须失败关闭。真实试点选择、验收矩阵、安全/许可证审查和 Go/No-Go 标准见 [试点验收清单](PILOT_ACCEPTANCE.md)。

种子仅注册目录、菜单、按钮和 API，不给既有角色授权。平台审核产品包和企业权限池，再在企业内授权角色，刷新会话。角色的菜单展开会带入部分下级权限，分配前核对最终权限集。停用模块后 System 保留资源及历史授权，过滤新签发的快照和旧令牌请求的导航。重新启用前重新审核留存授权并使旧会话失效。不要把一个已有模块的目录、菜单 ID 或权限前缀挪作他用。

## 权限与业务边界

四个页面只走浏览器 BFF，使用会话、CSRF 和字符串标识符。每项操作都有方法权限和审计。扩展只接受 ROW 企业上下文中的实际操作者，拒绝全局视图及代入身份。LucidX 新增的业务表均有租户、用户、部门、组织归属。流程定义、台账、报表、规则、授权记录均受业务数据范围限制。审批任务按租户和实际审批人查询，个人申请按租户和发起人查询。

| 页面 | 对应权限 | 业务限制 |
| --- | --- | --- |
| 流程审批 | `system:workflow:` 下的 `list/design/start/decide`，设计另需 `system:user:list` | 设计 1–12 个不同审批人的串行节点，下载带图形坐标的 BPMN。发起人不能是任何一位审批人，驳回终止。仅发布服务端生成的模型，禁止任意 XML、脚本和服务表达式。 |
| 经营报表 | `system:report:` 下的 `list/design/record/export`，邮箱另需 `field:email:write/masked/raw` | 台账按单号、入账日期、分类、金额、邮箱选列和排序，单号必选。预览最多 500 行，导出求查询与导出权限交集。XLSX、DOCX、PDF 共用服务端投影。 |
| 规则编排 | `system:rule:list/design/execute`，试算同时要求设计和执行 | 节点和文本双向编辑。只比较金额、数量、评分，返回固定标签。起始节点 `start`，最多 32 节点和 4096 字符，不执行 SQL。 |
| 集成管理 | `system:integration:list/connect/revoke`，列表还需 `system:apikey:list`，授予与撤销还需 `system:apikey:authorize` | 仅对已同步、启用、已绑定的企业 Key 开通状态查询。每份授权锁定绑定版本和用户。更换绑定、停用或同步失败后立即拒绝查询。 |

例如下面的规则在金额达到 1000 且数量达到 5 时要求复核。

```text
start IF amount >= 1000 THEN check ELSE pass
check IF quantity >= 5 THEN hold ELSE pass
hold RETURN 复核
pass RETURN 放行
```

中文 PDF 需要将获准使用且包含对应字形的 TTF 以只读方式挂入 System，设置 `lucidx.extensions.report.font` 为绝对路径，文件最大 32 MiB。未设置时使用内置西文字体，缺字明确失败。仓库不分发操作系统字体。[PDFBox 字体说明](https://pdfbox.apache.org/3.0/faq.html)

### Flowable 8 表审查清单

使用 Flowable 8.0.0 的 PostgreSQL common、engine、history 脚本。原始 LF 文件摘要见 V110000_1 的头注释。许可遵循 Apache-2.0。引擎关闭自动建表、异步执行、IDM 和事件注册。模型、任务、历史的访问见 [ApprovalEngine](../../lucidx-extensions/lucidx-workflow/src/main/java/com/lucidx/workflow/infrastructure/ApprovalEngine.java)。Flowable 使用宿主事务，见 [Spring 集成](https://www.flowable.com/open-source/docs/bpmn/ch05-Spring) 与 [多租户说明](https://www.flowable.com/open-source/docs/bpmn/ch18-Advanced)。

以下 32 张表属于引擎私有结构。部分存在直接租户列，部分通过所属流程、部署、任务或历史实例关联。只有版本和引擎级元数据可跨租户共享。不得将这些表用于业务 Mapper、租户忽略名单或普通报表源。禁用通用引擎 REST，先按租户和主体解析对象，再按唯一 ID 执行受控操作。任何引擎升级须复核下列关联和引擎 DDL。

| 用途与复核依据 | 引擎表 |
| --- | --- |
| 引擎版本及资源二进制，后者只能随已校验的资源访问 | ACT_GE_PROPERTY、ACT_GE_BYTEARRAY |
| 部署、模型、定义，按定义租户和部署归属访问 | ACT_RE_DEPLOYMENT、ACT_RE_MODEL、ACT_RE_PROCDEF、ACT_PROCDEF_INFO |
| 执行、任务、活动、变量与订阅，限制到租户内实例及指定审批人 | ACT_RU_EXECUTION、ACT_RU_TASK、ACT_RU_ACTINST、ACT_RU_VARIABLE、ACT_RU_EVENT_SUBSCR |
| 运行期与历史实体关联，跟随所属任务或流程 | ACT_RU_ENTITYLINK、ACT_RU_IDENTITYLINK、ACT_HI_ENTITYLINK、ACT_HI_IDENTITYLINK |
| 历史实例与详情，仅经所属流程读取 | ACT_HI_PROCINST、ACT_HI_ACTINST、ACT_HI_TASKINST、ACT_HI_TSK_LOG、ACT_HI_VARINST、ACT_HI_DETAIL、ACT_HI_COMMENT、ACT_HI_ATTACHMENT、ACT_EVT_LOG |
| 作业与批次结构按引擎版本保留，当前无异步执行器或批量任务 API | ACT_RU_JOB、ACT_RU_TIMER_JOB、ACT_RU_SUSPENDED_JOB、ACT_RU_DEADLETTER_JOB、ACT_RU_HISTORY_JOB、ACT_RU_EXTERNAL_JOB、FLW_RU_BATCH、FLW_RU_BATCH_PART |

## 集成渠道与开放入口

接入授权与回执在同一数据库事务中写入。`lucidx.notify.enabled=true` 是集成模块的依赖，默认渠道为站内信。其他渠道在适配器配置完整时才会显示。

| 开关 | 必备条件 | 目标 |
| --- | --- | --- |
| `lucidx.notify.webhook.enabled` | 固定 HTTPS endpoint 和独立令牌 | 管理员配置的单一 Webhook |
| `lucidx.notify.smtp.enabled` | 已启用 TLS 的 SMTP、发件人和外置认证信息 | 已绑定用户的有效邮箱 |
| `lucidx.extensions.integration.sms` | 同前缀下 `sms-endpoint` 和 `sms-token` | 已绑定用户的 E.164 手机号。固定 HTTPS POST，正文 `to`、`text`，请求带幂等键。429 可重试，超时及 5xx 保持待核实。 |
| `lucidx.extensions.integration.archive` | 启用私有 `ObjectStore`，生产使用 S3 兼容桶 | 以租户和回执 ID 分区的私有对象，重试复用同一对象键 |

V140000_1 扩展 V9 的投递渠道检查约束。先部署能按本实例可用渠道领取任务的所有消费者，再在首个实例上开集成。回退前停止签发并排空扩展渠道，核对死信和未知结果，避免旧消费者领取不支持的任务。若仍有积压，保留能处理该渠道的工作实例，禁止直接批量改写为成功。

启用开放入口时只允许 APISIX 所在网络访问 System 专用 TLS 服务，不能对外发布 Java 端口。按环境提供宿主 TLS、内部 DNS 和可信 CA。在真正提供 TLS 的实例上启用 `lucidx.extensions.integration.open=true`，由 Secret 注入 `lucidx.extensions.integration.edge-token`。APISIX 工作进程须通过 `nginx_config.envs` 和容器 Secret 获取同一个 `LUCIDX_EDGE_TOKEN`。此值独立于内部调用、短信和 APISIX Admin 凭据，不得向客户端返回或进入日志。禁止给普通路由管理者 APISIX Admin 写权限。

仅平台运维审核并下发 [专用路由](../../lucidx-deploy/apisix-cluster/extensions/status.yaml)，Admin API 目标为 `PUT /apisix/admin/routes/lx_ext_key_status_v1`，正文为该 YAML 转成的 JSON。核对受信任的固定上游地址、端口和证书主机名。模板假设使用专用的 `lucidx-system.lucidx.svc.cluster.local:8443`，并要求 APISIX 验证上游证书。默认安装不创建该 TLS 监听器。路由独立于可由业务管理员注册的动态路由，不允许把跳间凭据转发给自选地址。回读比对后，再对单个企业的专用 Key 授权。

- 客户端只签名 `GET /open/lucidx/v1/status` 和 GMT Date，HMAC-SHA256 有效时钟偏差最多 60 秒。APISIX 校验后清除签名，覆盖 Consumer 名称，按受管标签限制，再覆盖跳间令牌。System 逐次读取绑定、版本、账号及租户状态并检查专用授权，只返回授权标识、标签和状态。该接口拒绝查询字符串、Cookie 及透传的 Authorization。配置见 [HMAC](https://apisix.apache.org/docs/apisix/plugins/hmac-auth/)、[ACL](https://apisix.apache.org/docs/apisix/plugins/acl/)、[请求头重写](https://apisix.apache.org/docs/apisix/plugins/proxy-rewrite/)。
- 令牌用 [APISIX Secret 环境引用](https://apisix.apache.org/docs/apisix/terminology/secret/) 解析，上游用 [Admin API TLS 配置](https://apisix.apache.org/docs/apisix/admin-api/) 校验证书。独立安全链只匹配该 GET 路径，其余请求继续使用宿主安全链，详见 [Spring Security 多安全链](https://docs.spring.io/spring-security/reference/servlet/configuration/java.html)。
- 关闭该入口时先从 APISIX 停止路由和流量，再撤销授权、关闭开关并滚动重启。若跳间令牌泄露，应在隔离入口后轮换两端并核验回读，不能仅换 API-Key。

## 回退和复核

停写并备份。工作流先完成或安排保留未结实例，集成按前述顺序处理。先关该模块开关并重启，确认其 API、权限快照与导航不再可用，然后移除相应 JAR 或改回标准启动。保留扩展表和 Flyway 历史，不执行 clean，也不修改已应用脚本。应用回退只限数据库兼容的版本，必要时先在新库恢复历史备份并核对时间窗口。

仓库根目录下运行以下命令。前置条件为完整 Maven 构建、Docker、Python 依赖、前端依赖和 Playwright Chromium。全部使用临时资源，不连接现有实例，不自动部署到外部。

```powershell
python -u lucidx-deploy/scripts/verify_extensions.py matrix
python -u lucidx-deploy/scripts/verify_extensions.py e2e
python -u lucidx-deploy/scripts/verify_extension_edge.py
python -u lucidx-deploy/scripts/run_local_stack.py stack
```

设置 `LUCIDX_TEST_FONT` 可用本机 TTF 验证中文 PDF。开放入口测试在 Docker 内部网络中启动 APISIX、System 与 PostgreSQL，使用临时证书并保持双段 TLS 验证。APISIX 采用 [独立文件配置](https://apisix.apache.org/docs/apisix/deployment-modes/)，绑定和权限只在测试库创建，不代表已部署到线上，也不证明任一真实短信或邮件供应商已签约。
