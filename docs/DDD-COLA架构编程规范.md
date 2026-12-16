# SCOC 后端 DDD / COLA 架构编程规范

> 适用范围：scoc-service 全部后端 Java 模块（`cmp-scoc-fe`、`cmp-scoc-job-admin`、`sentinel` 除外）。
> 本规范沉淀自 P1（架构审计）→ P2（分层归位）→ P3（仓储网关）→ P4（CQRS + 充血模型）四阶段整改实践。
> 技术栈基线：Java 17 / Spring Boot 3.x / MyBatis-Plus（多租户拦截器）/ Lombok / Jackson。

---

## 1. 四层包结构（强制）

每个业务模块（以 `cmp-scoc-system` 为标准样板）统一采用以下包结构，包根为 `com.tywl.cmp.scoc.<module>`：

```
com.tywl.cmp.scoc.system
├── adapter                      # 适配层：协议接入，薄壳
│   └── web                      #   REST Controller，按业务域分子包
│       ├── iam / rbac / simcard / directional / pcap / ...
├── app                          # 应用层：用例编排，事务边界
│   ├── service                  #   XxxQueryService / XxxCommandService（接口或具体类）
│   │   └── impl                 #   XxxQueryServiceImpl / XxxCommandServiceImpl
│   ├── dto                      #   Cmd / Qry / VO / DTO / Result
│   │   ├── arthas / gateway     #   按业务域分子包
│   └── assembler                #   实体 ↔ DTO 装配器
├── domain                       # 领域层：业务核心，零框架依赖
│   ├── model
│   │   ├── entity               #   聚合根 / 实体（充血模型）
│   │   └── query                #   领域查询条件对象
│   ├── gateway                  #   仓储 / 外部依赖的接口（出站端口）
│   └── service                  #   领域服务（跨聚合业务规则）
│       └── impl
└── infrastructure               # 基础设施层：技术实现细节
    ├── gateway
    │   └── impl                 #   domain.gateway 接口的实现
    ├── dataobject               #   DO（数据库表映射对象）
    ├── mapper                   #   MyBatis-Plus Mapper
    ├── config / external / audit / init / workflow
```

### 1.1 各层职责一句话定义

| 层 | 职责 | 禁止事项 |
|---|---|---|
| adapter | 参数接收/校验、调用 app 服务、包装 `R<T>` 返回 | 禁止写业务逻辑、禁止直调 Mapper/Gateway |
| app | 用例编排、事务控制、DTO 装配、权限/租户上下文读取 | 禁止出现 SQL/Wrapper、禁止依赖 dataobject |
| domain | 实体行为、领域服务、gateway 接口定义 | 禁止 import 任何 Spring/MyBatis/infrastructure 类 |
| infrastructure | Gateway 实现、DO↔实体转换、ORM、外部系统调用 | 禁止被 domain 反向依赖 |

### 1.2 依赖方向（单向，违反即架构缺陷）

```
adapter → app → domain ← infrastructure
```

- `domain` 是核心，不依赖任何其他层。
- `infrastructure` 通过实现 `domain.gateway` 接口向内依赖（依赖倒置）。
- 任何"越层调用"（如 Controller 直调 Mapper、app 直用 DO）在 Code Review 中一票否决。

---

## 2. CQRS 应用服务规范（P4 核心成果）

### 2.1 服务命名与拆分标准

应用服务**不允许**存在读写混合的 `XxxAppService`，必须按职责拆为两个服务：

| 服务 | 职责 | 命名 |
|---|---|---|
| 查询服务 | 无 DB 写、无状态变更的只读操作 | `XxxQueryService`（+`Impl`） |
| 命令服务 | insert / update / delete / 审批提交 / 状态流转 | `XxxCommandService`（+`Impl`） |

**读写判定标准**：方法内只要触发任何一次写操作（含级联写、快照落库、审计写入），整个方法归 Command；纯粹的"读取 + 计算 + 返回"归 Query。

### 2.2 接口型 vs 具体类型

- 原服务为 `接口 + Impl` → 拆分后保持 `接口 + Impl` 风格；
- 原服务为 `@Service` 具体类（如 `PcapAnalysisQueryService`）→ 拆分后保持具体类风格，不强行加接口。

```java
// 具体类风格示例（无接口）
@Slf4j
@Service
@RequiredArgsConstructor
public class PcapAnalysisQueryService {

    private final PcapAnalysisService pcapAnalysisService;

    /** 可选注入：环境不具备时为 null，使用前必须经守卫方法检查 */
    @Autowired(required = false)
    private LiveCaptureService liveCaptureService;
    // ...
}
```

### 2.3 嵌套类型与常量的归属规则

- 嵌套 `record`（视图对象、入参对象）**按使用侧归属**：
  - Query 返回的视图 record（如 `GroupDetail`、`MemberView`）定义在 `XxxQueryService` 内；
  - Command 的入参/结果 record（如 `AddressInput`、`SaveAddressResult`）定义在 `XxxCommandService` 内。
- 常量按语义归属：查询用的类型常量（如 `ADDR_TYPE_IP`）归 Query；写入/审批相关常量（如 `APPROVAL_PENDING`）归 Command。
- 若 Query 与 Command 都需要同一私有 helper / 守卫方法 / 可选注入字段，**在两侧分别复制**，禁止互相引用（保持两服务可独立演进）。

### 2.4 事务规范

- 事务注解只出现在 **CommandServiceImpl** 的公开方法上：

```java
@Override
@Transactional(rollbackFor = Exception.class)
public SaveAddressResult saveAddresses(Long groupId, List<AddressInput> addresses) { ... }
```

- QueryService **禁止**声明写事务；确需一致性读时使用 `@Transactional(readOnly = true)`。
- `rollbackFor = Exception.class` 为强制写法，防止受检异常不回滚。

### 2.5 Controller 适配规范

- 混合 Controller → **双注入**：

```java
@RestController
@RequiredArgsConstructor
@RequestMapping("/directional/config")
public class CmpDirectionalConfigController {
    private final CmpDirectionalQueryService cmpDirectionalQueryService;
    private final CmpDirectionalCommandService cmpDirectionalCommandService;
}
```

- 纯查询 Controller → 仅注入 `QueryService`（如 `CmpDirectionalAccessController`）。
- HTTP 语义与 CQRS 对齐：`GET` 只调 Query；`POST` 只调 Command（`POST` 用于复杂条件查询时例外，但仍须调 Query）。写入与删除语义统一用 `POST` 表达，不使用 `PUT` / `DELETE`——生产 WAF 会拦截，见 §6.7。
- Controller 方法体不超过"取上下文 → 调服务 → 包装返回"三步；返回统一 `R<T>`，嵌套视图类型直接引用服务内 record：`R<CmpDirectionalQueryService.GroupDetail>`。

---

## 3. DTO 命名规范

| 类型 | 后缀 | 所在包 | 示例 |
|---|---|---|---|
| 查询请求 | `Qry` | `app.dto` | `AppLogQry`、`MessagePageQry` |
| 命令请求 | `Cmd` | `app.dto` | `ChangePasswordCmd`、`StartProcessCmd`、`ArthasExecCmd` |
| 返回视图 | `VO` / `DTO` / `Result` | `app.dto` | 保持现名，不强制改造 |
| 领域查询条件 | 无固定后缀 | `domain.model.query` | 供 gateway 接口签名使用 |

补充规则：

- 禁止再新建 `XxxRequest` 命名的请求类；存量遗留发现即改。
- Qry/Cmd 是应用层入参，**不得**下渗到 domain 层签名中；domain 层用实体或 `model.query` 对象。
- 简单场景（≤2 个基本类型参数）不强制包 DTO，直接用方法参数。

---

## 4. 充血模型规范（P4 核心成果）

### 4.1 原则

- 实体（`domain.model.entity`）不允许是纯 getter/setter 的贫血袋子；**状态流转、业务校验、不变量维护必须是实体自己的方法**。
- 应用服务只做编排（取数 → 调用实体行为 → 经 gateway 落库），不复制粘贴实体内部的状态判断逻辑。

### 4.2 实体行为示例（定向组审批）

```java
// ✅ 正确：CommandServiceImpl 中编排，行为在实体上
CmpDirectionalGroup group = groupGateway.getById(groupId);
group.submitApproval(approvalId);       // 实体自校验状态并流转
groupGateway.update(group);

approval.approve(operator);             // 审批实体自身流转
approvalGateway.update(approval);
```

```java
// ❌ 错误：贫血写法，业务规则泄漏到应用层
if ("PENDING".equals(group.getApprovalStatus())) {   // 状态判断散落
    group.setApprovalStatus("APPROVED");             // 裸 setter 改状态
    group.setApprovalId(null);
}
```

### 4.3 判定何时下沉

满足任一条件即应下沉为实体方法：

1. 同一段状态判断/流转逻辑在 ≥2 处应用服务出现；
2. 逻辑只依赖实体自身字段（不需要额外查库）；
3. 涉及实体不变量（如"审批中不允许再次提交"）。

需要跨聚合协作或查库才能完成的规则 → 放 `domain.service` 领域服务，不硬塞进实体。

---

## 5. 仓储网关规范（P3 核心成果）

### 5.1 接口定义在 domain，实现在 infrastructure

```java
// domain/gateway/CmpDirectionalGroupGateway.java —— 纯接口，零框架依赖
public interface CmpDirectionalGroupGateway {
    CmpDirectionalGroup getById(Long id);
    List<String> listBizValues(String bizType, Collection<String> groupNos);
    void update(CmpDirectionalGroup group);
}
```

```java
// infrastructure/gateway/impl/CmpDirectionalGroupGatewayImpl.java
@Component
@RequiredArgsConstructor
public class CmpDirectionalGroupGatewayImpl implements CmpDirectionalGroupGateway {
    private final CmpDirectionalGroupMapper mapper;
    // DO ↔ 领域实体的转换只发生在这里
}
```

### 5.2 强制规则

- `LambdaQueryWrapper`、`Page<DO>`、Mapper 引用**只允许出现在 infrastructure 层**。
- DO（`infrastructure.dataobject`）不得穿透到 app / adapter / domain；gateway 实现负责 DO↔实体互转。
- gateway 接口方法语义化命名（`listBizValues`、`deleteByGroupId`），禁止暴露 `selectList(Wrapper)` 这类 ORM 语义。
- 外部系统（短信、MinIO、Kafka、第三方 API）同样走 `domain.gateway` 接口 + `infrastructure.external` 实现。

---

## 6. 通用编码约定

### 6.1 注入与构造

- 统一 `@RequiredArgsConstructor` + `private final` 构造注入；
- 可选依赖（环境相关组件，如 libpcap/tcpdump）使用字段级 `@Autowired(required = false)` + 私有守卫方法：

```java
private void checkTcpdumpAvailable() {
    if (tcpdumpCaptureService == null) {
        throw new ServiceException("tcpdump 抓包功能不可用（服务器未安装 tcpdump 或功能已禁用）");
    }
}
```

### 6.2 异常与返回

- 业务异常统一抛 `ServiceException`（`com.tywl.cmp.scoc.common.core.exception`），带用户可读中文消息；
- Controller 不做 try-catch 吞异常，交由全局异常处理器包装 `R`。

### 6.3 JSON 与快照

- 需要 JSON 序列化的服务持有 `static final ObjectMapper OBJECT_MAPPER` 复用实例；
- 泛型反序列化使用 `TypeReference`：`OBJECT_MAPPER.readValue(json, new TypeReference<List<AddressInput>>() {})`。

### 6.4 多租户

- 业务代码**不手写** `tenant_id` 条件，依赖 MyBatis-Plus `TenantLineInnerInterceptor` 自动改写；
- 需要读取租户上下文时统一用 `TenantContext` / `SecurityContext`，禁止从请求头自行解析。

### 6.5 日志

- 类上 `@Slf4j`；关键写操作（审批、状态流转、批量导入）打 INFO 带业务标识；异常打 ERROR 带堆栈：
  `log.error("PCAP 文件解析失败: {}", e.getMessage(), e);`

### 6.6 变量声明与排版（强制）

- **禁用 `var`**：局部变量一律显式声明类型，含 `for (var ...)`、`try (var ...)`
  ；工厂方法与泛型返回值按方法签名推断到最精确类型（嵌套类型用外部类限定名，如 `KongHmacSigner.SignedHeaders`）：

```java
List<Order> orders = gateway.findByCustomer(customerId);

try(
InputStream stream = new ClassPathResource(path).getInputStream()){
        SQL_SCRIPT.

execute(stream);
}
```

- **`if` 必须带花括号**：`if` / `else` / `for` / `while` 禁止单行省略花括号，即使只有一条语句：

```java
if(StringUtils.isBlank(username)){
        throw new

ServiceException("用户名不能为空");
}
```

- **疏朗排版**：方法内按"校验 → 取数 → 组装 → 返回"分段，段落之间空行分隔；方法参数超过两个或超出
  行宽时逐行换行缩进；方法链式调用超过一屏时逐级换行，保持 `.` 对齐：

```java
StepVerifier.create(service.authorize("ak"))
        .

expectNext(expected)
        .

verifyComplete();
```

### 6.7 对外接口与 WAF 约束（强制）

生产前置电信 C-AONE WAF（openresty），下列约束违反后**接口直接 403，后端一行日志都没有**，只能从前端现象反推。

| 约束 | 规则 |
|---|---|
| HTTP 方法 | 只允许 `GET` / `POST` / `HEAD` / `OPTIONS`；`PUT` / `DELETE` / `PATCH` 上线即被拦。这是全项目用 `POST` 表达写操作、接口不出现 RESTful 动词的唯一原因。 |
| 路径关键词 | 路径禁止包含 `health` / `check` / `status` 等扫描器高频词。WAF 按关键词匹配敏感路径：实测 `/source/health` 无论 `GET` 还是 `POST + 加密信封` 一律 403，改名 `/source/connectivity` 后立刻 200，方法、body、token、Cookie 全不变。 |
| URL 参数形态 | 带参 `GET` 会被 WAF 注入的挑战脚本改写为 `?<无参数名 base64url 密文>`。**F12 Network 里看到的 URL 不是前端真实发出的**，排查时不能据此判断代码写法，以工作区源码和后端日志为准。 |
| 响应内容 | 响应体含系统指纹（`SELECT version()` 原串、库大小等）会被拦，此类接口必须走混合加密信封（`@DsEncryptedBody` + 响应加密 Advice），让 `R.data` 整体加密出网。 |
| 请求内容 | 携带 SQL、连接密码、用户自填值的请求必须走加密信封，禁止明文传输。 |

拦截特征：`403 Forbidden` + `Content-Type: text/html` + `Server: openresty`，响应体是 `<title>403错误</title>`。**看到这个组合不要去查后端**，问题一定在网关之前。

排查手法（不改代码、不部署）：在出问题的页面 F12 Console 执行，故意传空 body，靠"403 来自 WAF / 其他状态码来自后端"区分拦截层：

```js
const base = '/api/system/datasource/source'
const auth = 'Bearer ' + (JSON.parse(localStorage.getItem('user') || '{}').accessToken || '')
const probe = async (p) => {
  const r = await fetch(base + p, {
    method: 'POST',
    headers: {'Content-Type': 'application/json', Authorization: auth},
    body: '{}',
  })
  console.log(p, '→', r.status)
}
await probe('/test')          // 基线：应进后端
await probe('/health')        // 疑似被拦的路径
await probe('/connectivity')  // 候选新路径
```

新增接口前先跑一遍确认路径可通，比写完代码部署上去再排查省一整轮。

前端配套要求：HTTP 层失败的展示文案必须透出状态码（如 `探测请求被网关或 WAF 拦截（HTTP 403）`），禁止用 `连通性探测失败` 这类兜底文案——兜底文案会把 403 这个唯一线索销毁。

### 6.8 文件下载与对象存储地址（强制）

对象存储（MinIO）只在内网可达，其 endpoint（`scoc.minio.endpoint`）在公网不可解析。任何把对象存储地址交给浏览器的写法，在公网环境都会表现为 `ERR_CONNECTION_TIMED_OUT`。

| 约束 | 规则 |
|---|---|
| 禁止下发对象地址 | 接口禁止返回预签名 URL、`location`、`http://<endpoint>/<bucket>/<key>` 等对象存储地址；也禁止把这类地址写入业务数据（表单 JSON、任务详情等）。禁止为此新增预签名端点。 |
| 统一同源代理 | 下载 / 预览一律走本服务的流式代理接口：后端 `MinioTemplate.getObject` 取流，`StreamingResponseBody` 转发，响应头带 `Content-Disposition`（RFC 5987 `filename*=UTF-8''...`）与 `X-Accel-Buffering: no`（关闭 nginx 缓冲，避免大文件被整块攒在内存/磁盘）。 |
| 前端统一 blob | 前端使用 `src/utils/blobDownload.ts` 的 `fetchBlob` + `saveBlob`：`responseType: 'blob'` 且 `timeout: 0`（绕开全局 15s 超时），并由 `fetchBlob` 识别「伪装成 blob 的 JSON 错误信封」，否则错误 JSON 会被当 0 字节文件保存。 |
| 附件 key 由后端生成 | 上传接口返回 `objectKey`（如 `attachments/{tenantId}/yyyyMM/{uuid}-{name}`），前端只持有 key 与同源代理 URL；读取时后端按 key 前缀校验租户归属，禁止让前端拼接或传入任意对象路径。 |

参考实现：`ExportTaskController#downloadFile`（导出文件）、`FileAttachmentController`（审批附件）；设计取舍见 `docs/plans/2026-11-17-public-download-proxy-design.md`。

## 7. 多租户 SaaS 权限域（租户 / 产品包 / RBAC / 菜单 / 角色）

> 6.4 只覆盖「租户过滤插件」一层；本节覆盖**权限语义**：菜单字典 → 产品包 → 企业权限池 → 角色授权。
> 本节所有结论均在 `cmp-scoc-system` 代码与生产库（`172.25.125.33:18921/cmp_scoc`，schema `system`）实测过；
> 涉及具体计数的地方不写死数字，一律用 7.5 的 SQL 现取。

### 7.1 事实模型：一条写链路 + 一条读链路

```
写（有闸门，逐层收敛）
 scoc_menu(全局字典) ──▶ scoc_tenant_package_menu ──▶ scoc_tenant_permission ──▶ scoc_role_menu
        │   包能力集（模板）     │   企业权限池（写时上限）    │   角色授权
        │                      │                        │
        │                      │  default 平台租户：由 platform_full 发布钩子同步
        │                      └──── 订阅 scoc_tenant_subscription（每租户唯一 ACTIVE）
        ▼
读（只有一条，且不求交池）
 scoc_role_menu + scoc_menu ──▶ JWT.permissions（selectPermsByUserInTenant）
                            └─▶ 侧边栏 / 动态路由（selectGrantedMenusByUser + NavMenuResolver）
```

| 概念 | 事实 |
|---|---|
| `scoc_menu` | 全局字典，**无 `tenant_id`**（已进 `TenantProperties` 豁免表）；`scope`：`P` 平台专属 / `B` 平台与租户共用 / `T` 租户业务；`menu_type`：`M` 目录 / `C` 菜单 / `F` 按钮（`F` 只承载 `perms`，不进导航） |
| 权限池的定位 | **写时上限与校验器，不是运行时事实源**。两条读路径只 JOIN `scoc_role_menu`，不查池 |
| `source_package_id` | 该池行**首次由哪个包版本引入**；`replaceBase` 是 diff 式收敛，交集行不改写该字段，**不是当前归属** |
| `default` | 平台租户（`MODE_PLATFORM`），不是客户企业；不出现在企业管理列表，禁止换订/分发到其他包 |
| 三身份 | `MODE_PLATFORM`（default，未代入）/ `MODE_TENANT` / `MODE_ACTING`（超管代入），统一由 `NavMenuResolver` 判定 |

### 7.2 强制规则（违反即线上事故）

| # | 规则 | 违反后果 |
|---|---|---|
| R1 | **读路径只认 `scoc_role_menu`**。排查「为什么看不到/没权限」先查授权表，不要去池里找 | 按「池=事实源」排查会得出「通路断了」的错误结论 |
| R2 | **候选树与写时校验必须同源**：同一入口给出「能勾什么」，同一集合决定「能存什么」 | 树里有、保存 400；或树里没有、保存时被全量覆盖静默删掉 |
| R3 | 凡**全量覆盖写**（`assignMenus`、`replaceMenuIds`），候选树必须保留停用行（前端置灰） | 菜单停用期间保存一次角色/包 → 该菜单授权被物理删除且不可恢复 |
| R4 | `P` 类菜单只允许进入**平台内部包**（`sellable='0'`，即 `platform_full`）的能力集；可售包一律拒绝新增（历史版本里已存在的 P 允许原样保留，清理属数据卫生而非运行必需） | 平台菜单随可售包下发进企业池，`P/B` 语义失效 |
| R5 | 平台内部包**发布即同步**：`publish()` 调用 `applyPlatformUpgrade`，把能力集（含 P，**不做** `excludePlatformOnly`）收敛到 default 池并把 ACTIVE 订阅翻到该版本 | 断链：包能勾 P，但角色授权树读池看不到、勾不上 |
| R6 | `default` 只能**在本包编码内升级**（`requirePlatformUpgradeOnly`），禁止换成企业包 | 换订会把 P 计入 removed，平台菜单授权被级联物理删除，且无法换回（`platform_full` 不可售） |
| R7 | 菜单可见性判定**唯一入口 `NavMenuResolver.resolve`**，前端禁止自算一套 | 管理页与侧边栏结论不一致，排查时互相打脸 |
| R8 | 菜单删除必须在**同一事务**内级联清三类引用（包能力集 / 池 / 角色授权）；软删必须走 `deleteById` 或显式 UPDATE | 用 `setDelFlag("1")+save()` 会被 MyBatis-Plus 逻辑删除字段吞掉：界面成功、数据不动 |
| R9 | 租户维度读写的网关方法**必须显式传 `tenantId`**，不提供「当前上下文」兜底重载 | 平台运营代看企业时误读写自己的租户 |
| R10 | 发布/换订这类会改变权限集合的写操作，要在能力集真有增删时递增 `session_version` | 用户静默持有旧权限到 token 过期；反之无变化也 bump 会把全平台账号踢下线 |

### 7.3 典型踩坑（现象 → 根因 → 处理）

**① 新增 P 类菜单后，角色「分配权限」树里看不到、勾不上**
- 根因：授权树读池（`selectPoolTree`），而新菜单没进 default 池；池缺行是因为 default 被禁止换订，包侧变化不会自动流到池。
- 处理：走 R5 链路（派生内部包新版本 → 勾 P → 发布自动同步池+订阅）。**不要再写「只插 `scoc_role_menu`」的 SQL** —— 那会造出「越池授权」，且下次保存角色时被前端按树裁剪掉。

**② 菜单停用后，管理页再也看不到它**
- 根因（已修复）：`selectAllMenus` 曾硬编码 `status='0'`；现在 `status` 是可选条件，管理页可传空看全部。
- 注意：停用态在候选树里是**置灰保留**，不是消失；若某天它又消失了，先查查询是否被加了 `status` 过滤。

**③ 保存角色后授权少了 / 保存包后能力集少了**
- 根因：全量覆盖 + 候选树缺行（见 R3），或前端提交时按「树内已知 ID」裁剪。
- 处理：先比对「保存前授权行数 vs 候选树节点数」，再怀疑代码。

**④ 字典、包能力集、池三处数量对不上**
- 根因：三者由不同写路径维护（字典靠菜单管理，包靠发布，池靠订阅/发布钩子），任一路径漏跑都会漂移。
- 处理：跑 7.5 的四条只读 SQL；**不要用历史记录里的数字当基线**，现取现比。

**⑤ 给 `default` 换了企业包，平台管理菜单集体消失**
- 根因：换订收敛时 `excludePlatformOnly` 把 P 计入 removed，`replaceBase` 删池行 + `revokeByMenuIds` 删授权 + bump 会话版本。
- 处理：已被 R6 守卫拦截（接口层硬拦，列表里也选不到 default）；**只能用 SQL 修复**，不要试图在界面上换回。

**⑥ 界面报保存成功但数据没变**
- 根因：`updateById` 默认只更新非 null 字段 + 前后端字段名不一致（`nickname` / `nickName`）；逻辑删除字段被全局 `logic-delete-field` 排除在 UPDATE 之外。
- 处理：验收时同时取 `update_by` / `update_time` 判断是否真落库，不能只看业务字段值。

**⑦ 验收/清理 SQL 返回 0 行，被误读为「已清理干净」**
- 根因：谓词用了可在界面编辑的字段（`role_key`、`username`、中文名称），被改过就匹配不到；或中文字面量经终端 heredoc 传输被污染。
- 处理：一律用主键（`menu_id` / `role_id` / `package_id`）或 `component` / `perms` 等稳定标识；目标行可能已不存在时，从引用表侧用 `NOT EXISTS` 反查。

**⑧ 产品包「推演导航」里看不到平台专属菜单**
- 说明：`previewPackageNav` 按**企业口径**无条件剔除 P。平台内部包的推演结果天然不含 P，**不能据此判断能力集缺项**，要看 `scoc_tenant_package_menu` 本身（7.5 第 2 条）。

### 7.4 改动权限域功能时的检查清单

- [ ] 我改的是**读口径**还是**写链路**？读口径只动 `ScocMenuQueryServiceImpl`，写链路要同时核对称树与校验。
- [ ] 新增/修改候选树后，是否同步了「写时校验集合」？（R2）
- [ ] 候选树是否保留了停用行并交给前端置灰？（R3）
- [ ] 是否引入了 `P` 的新入口？可售包必须拒绝（R4）；内部包要走发布钩子（R5）。
- [ ] 涉及 `default` 的写操作，是否被 `requireNotPlatformTenant` / `requirePlatformUpgradeOnly` 覆盖？（R6）
- [ ] 是否有新的「企业能不能用」判断绕过了池，或新的「平不平台」判断绕过了 `NavMenuResolver`？（R1/R7）
- [ ] 全量覆盖写是否在同一事务内，失败是否整体回滚？
- [ ] 会改变权限集合的操作，是否处理了 `session_version`？（R10）
- [ ] 单测是否覆盖：平台模式 / 企业模式 / 跨租户拒绝 三条分支？
- [ ] 验收 SQL 是否只用主键与稳定标识做谓词？（踩坑⑦）

### 7.5 只读自检 SQL（生产 Pod 内执行）

```sql
-- 1) 可售包里是否残留平台专属菜单（应为 0）
SELECT p.package_code, p.version, count(*) AS p_rows
  FROM system.scoc_tenant_package p
  JOIN system.scoc_tenant_package_menu pm ON pm.package_id = p.package_id
  JOIN system.scoc_menu m ON m.menu_id = pm.menu_id
 WHERE p.del_flag = '0' AND p.sellable = '1' AND m.scope = 'P'
 GROUP BY p.package_code, p.version;

-- 2) 内部包最新版能力集 vs 全量字典（双向差集，应为 0/0）
WITH latest AS (
    SELECT package_id FROM system.scoc_tenant_package
     WHERE package_code = 'platform_full' AND del_flag = '0'
     ORDER BY version DESC LIMIT 1
)
SELECT 'dict_minus_pkg' AS kind, count(*) FROM system.scoc_menu m
 WHERE m.del_flag = '0'
   AND NOT EXISTS (SELECT 1 FROM system.scoc_tenant_package_menu pm
                    JOIN latest l ON l.package_id = pm.package_id
                    WHERE pm.menu_id = m.menu_id)
UNION ALL
SELECT 'pkg_minus_dict', count(*) FROM system.scoc_tenant_package_menu pm
  JOIN latest l ON l.package_id = pm.package_id
 WHERE NOT EXISTS (SELECT 1 FROM system.scoc_menu m
                    WHERE m.menu_id = pm.menu_id AND m.del_flag = '0');

-- 3) default 池 vs ACTIVE 包能力集（应为 0/0；非 0 说明发布钩子或换订漏跑）
WITH act AS (
    SELECT package_id FROM system.scoc_tenant_subscription
     WHERE tenant_id = 'default' AND status = 'ACTIVE'
     ORDER BY effective_time DESC NULLS LAST LIMIT 1
)
SELECT 'pkg_minus_pool' AS kind, count(*) FROM system.scoc_tenant_package_menu pm
  JOIN act a ON a.package_id = pm.package_id
 WHERE NOT EXISTS (SELECT 1 FROM system.scoc_tenant_permission p
                    WHERE p.tenant_id = 'default' AND p.menu_id = pm.menu_id)
UNION ALL
SELECT 'pool_minus_pkg', count(*) FROM system.scoc_tenant_permission p
 WHERE p.tenant_id = 'default' AND p.is_base = '1'
   AND NOT EXISTS (SELECT 1 FROM system.scoc_tenant_package_menu pm
                    JOIN act a ON a.package_id = pm.package_id
                    WHERE pm.menu_id = p.menu_id);

-- 4) 越池授权（角色授权行不在本企业池内，应为 0 行）
SELECT rm.tenant_id, rm.role_id, count(*) AS outside_rows
  FROM system.scoc_role_menu rm
 WHERE NOT EXISTS (SELECT 1 FROM system.scoc_tenant_permission p
                    WHERE p.tenant_id = rm.tenant_id AND p.menu_id = rm.menu_id)
 GROUP BY rm.tenant_id, rm.role_id;
```

### 7.5.1 SQL 种子/授权脚本约束（强制）

- `sql/system/agent-platform-menu.sql` 只写菜单字典，不授角色；`scope='P'` 菜单（如 990015 注册工具）
  只允许随 `platform_full` 内部包发布同步到 `default` 池，禁止进入任何企业权限池。
- `sql/system/agent-platform-grant.sql` 只授 `scope='T'`；禁止对 `default` 执行；租户/角色必须存在且启用；
  池行 `is_base='0'` 属于平台手工追加；角色授权实际新增时才递增 `session_version`。
- 上线/授权后执行 `sql/system/agent-platform-permission-check.sql`（`BEGIN READ ONLY`）：
  P 越池、P 角色授权、Agent 菜单越池、`is_base='1'` 缺 ACTIVE 包能力集、可售包最新版本携带 P
  均应为 0 行；`default` 池与 `platform_full` 最新能力集应为 0/0/0/0。

### 7.6 租户（企业管理）侧补充规则

| # | 规则 | 说明 / 违反后果 |
|---|---|---|
| R11 | `default` **不得出现在企业管理列表**。`pageByCondition` 在查询层就 `.ne(tenantId, 'default')` | 这不是 bug，是防误操作的硬隔离；不要为了「方便看」把它放开，只能通过租户切换器只读查看 |
| R12 | 停用/回收租户**不等于切断访问**：`status='1'` 只拦新登录，存量 access token 在 TTL 内仍有效 | 需要立即止血时递增 `scoc_tenant.session_version`（会踢掉该租户全员），并先确认 TTL 与业务影响 |
| R13 | 回收租户必须**按引用链清除**（先 count 校验，再 `user_role` → `role_menu` → `tenant_permission` → 主表），全部在同事务 | 只删主表会留幽灵绑定：角色删不掉、权限串仍能拼出来 |
| R14 | 主账号唯一靠**部分唯一索引**：`account_level='2' AND del_flag='0'`；`default` 下全为 level-1（`ck_user_default_level1` CHECK） | 新增用户时 `account_level` 由后端推导（default→'1'，其他→'3'），**不接受前端传值** |
| R15 | 额度解析优先取**租户列** `scoc_tenant.max_users`（`NOT NULL DEFAULT 50`），包级默认额度会被短路 | 只改产品包 `max_users` 不会生效；改额度用租户编辑或 `overrideQuota`，且降额不得低于已用人数 |
| R16 | 换订/分发前的差异预览与执行必须用**同一口径**（同一个 `buildPreview`） | 两处各写一套过滤，会让「预览新增 0 项」与实际写池不一致 |

> 陷阱提醒：验收「企业侧看不到某菜单」时，先查该企业 ACTIVE 订阅与池的双向差集（7.5 第 3 条改成对应 tenant_id），
> 再去怀疑导航过滤；现网经验里绝大多数是池/订阅没同步，不是 `NavMenuResolver` 判错。

### 7.7 代码位置速查

| 关注点 | 位置 |
|---|---|
| 字典 / 池 / 授权 SQL | `cmp-scoc-system/.../infrastructure/mapper/ScocMenuMapper.java` |
| 查询口径（管理视图 / 候选树 / 池树 / 导航 / 推演） | `app/service/impl/ScocMenuQueryServiceImpl.java` |
| 菜单可见性与遮挡原因（唯一实现） | `domain/service/NavMenuResolver.java` |
| 角色授权写入（全量覆盖 + 权限池校验） | `app/service/impl/ScocRoleCommandServiceImpl.java` |
| 产品包能力集校验与发布 | `app/service/impl/TenantPackageServiceImpl.java`（`validateMenuIds` / `publish`） |
| 订阅换版与平台内部包同步 | `app/service/impl/TenantSubscriptionServiceImpl.java`（`buildPreview` / `apply` / `applyPlatformUpgrade`） |
| 池写入（基线收敛 / 手工追加） | `app/service/impl/TenantPermissionServiceImpl.java` |
| 菜单删除级联 | `app/service/impl/ScocMenuCommandServiceImpl.java` + `ScocMenuMapper.delete*RefsByMenuId` |
| 接口层 | `adapter/web/rbac/Scoc{Tenant,TenantPackage,TenantPermission,TenantSubscription,Menu,Role,User}Controller.java` |
| 建表与注释 | `sql/system/init-system.sql` |

> 变更权限域功能时，先读本节 + `docs/多租户SaaS-租户产品包RBAC功能与数据流转梳理.md`（结构梳理与历史缺陷记录），
> 两者冲突时以**当前代码 + 本节强制规则**为准；结构文档里的历史计数已过期，不要当基线。

