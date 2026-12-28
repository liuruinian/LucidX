# 版本、制品与发布验收

本地演练保持 **No-Go**。本仓库只声明 PostgreSQL 16 + ROW。通过自动化与运维演练后，
还需要真实客户试点、独立安全与许可证复核、交付授权及站点审批。详见[版本说明](../RELEASE_NOTES.md)。

## 版本与分支

- 计划版本使用 `MAJOR.MINOR.PATCH`，候选版使用 `-rc.N`，开发期允许 `-SNAPSHOT`。
  补丁版仅含兼容修复。次版本允许新增可选功能及向前兼容迁移。主版本处理破坏性 API、
  数据结构或会话格式变更，必须先给出迁移、兼容窗口与退出方案。0.x 在试用范围内逐版声明兼容性。
- 建议从已评审的主线建立 `release/X.Y` 维护分支，修复经评审后回合主线。限制写权限与强推，
  候选和正式标签必须唯一且受保护。记录基础版本、源码提交、审核人和签发记录。
  只从干净的 `vX.Y.Z` 或 `vX.Y.Z-rc.N` 标签构建商业候选。前后端项目版本须一致。
  快照和未提交变更只能走本地演练。RC 最多部署到 staging。
- 版本变更同时更新 Maven 父工程、BOM、各子模块引用、前端包及锁文件、模板基线、发布说明和兼容矩阵。
  更新校验基准需要评审真实变更，禁止用覆盖基准的方式消除测试失败。

## 本地交付包

在可追溯源码目录执行，输出选择仓库外的新目录。用经过校验的 Linux amd64 或相应本机版本的
Syft、Grype、Trivy。工具版本与 Linux 下载摘要见[安装脚本](../../.github/scripts/install-supply.sh)。
联网准备数据库时只更新工具和公开漏洞库。真正的扫描使用本机镜像和离线数据库。

先执行静态供应链预检，确认工具哈希、交付门禁和审批接线未被绕过；安装扫描器后再执行
`python .github/scripts/check_supply_chain.py --require-tools`。已有交付包和证据目录时，可追加
`--package "$NEW_DIRECTORY" --evidence "$PROOF"` 复用现有完整性复核。

```sh
grype db update
trivy image --download-db-only
trivy image --download-java-db-only
python .github/scripts/check_runtime_dependencies.py
python .github/scripts/check_supply_chain.py --require-tools
python lucidx-deploy/scripts/quickstart.py images --tag "$LOCAL_TAG" --revision "local-$LOCAL_TAG"
python lucidx-deploy/release/delivery.py --local --tag "$LOCAL_TAG" --output "$NEW_DIRECTORY"
python lucidx-deploy/release/bundle.py --verify "$NEW_DIRECTORY"
```

执行前按[项目门禁](../../AGENTS.PROJECT.md)准备通过完整测试的四个可执行 JAR 和前端 `dist`。
`LOCAL_TAG` 使用未占用的 `local-` 开头的唯一标签。需要 Docker 支持 BuildKit 与带 `index.json` 的 OCI 导出。
本地演练使用当前工作区，包括未忽略的新源码。只允许已审查的源码文件类型，排除运行时和执行记录目录。
不得放入个人文件、客户资产或运行时配置。正式包必须由受保护的流水线从干净标签创建。

| 交付文件 | 核验方式 |
| --- | --- |
| `source.zip`、`sources.json`、`source.json` | 固定顺序和成员时间，逐文件 SHA-256。提交、是否有本地改动、版本、迁移和配置模板摘要可独立核对 |
| `oci/*.tar` | 五个镜像的离线导出。核对清单、平台、版本标签、配置与层摘要，逐字节比较 JAR、Nginx 配置和所有前端成品 |
| `sbom/*.cdx.json` | 每个镜像一份 CycloneDX，另有包含开发依赖的前端锁文件清单。核对数据库日期和实际软件包覆盖 |
| `release.json` | 关联镜像 ID、离线 manifest、tar、应用文件、SBOM、扫描工具和剩余风险。发现高危、严重或凭据即停止 |
| `third-party.json`、`LICENSE`、`RELEASE_NOTES.md` | 每个组件的声明许可证及待复核标记，项目许可正文和版本说明。自动清单不构成法律确认 |
| `SHA256SUMS` | 逐文件检查，拒绝重复路径、缺件、修改、符号链接和多余文件。摘要清单本身须经独立的可信通道确认 |

### 接收方复验

1. 在解压或执行前从已审核的交接记录获取 `SHA256SUMS` 的摘要，独立复算。可用
   `Get-FileHash -Algorithm SHA256` 或 `sha256sum`。拒绝仅凭同一目录提供的摘要批准来源。
2. 用受信版本的 `bundle.py --verify` 核对全量内容，随后解开源码至空目录。没有受信脚本时先用系统工具逐行核对
   `SHA256SUMS`。检查 `release.json`、`source.json` 的版本、来源、范围和变更说明。
3. 在新建的隔离环境从源码完成[一键登录](../ops/README.md#本地体验)，另测生成、租户边界、
   [升级](../UPGRADE.md)、[回退](../ROLLBACK.md)和[恢复](../BACKUP_RESTORE.md)。
   离线导入先确认专用 Docker 环境中不存在同名标签，再按受信清单对每份 tar 执行 `docker image load -i`，
   用 `docker image inspect` 对照 `imageID`。注册表部署使用 `images.json` 中的远端 manifest 摘要。
4. 非原作者在授权环境独立复验并签署结果。开发者自己的本地复测单独记录。
   归档脱敏的命令、起止时间、退出码、用例统计、性能、恢复和制品摘要。禁止归档令牌、会话、客户原始数据与完整诊断日志。

## 本地验收复核

只执行已授权且已检查的本地源码。先通过独立受信记录确认交付目录、证据目录两份 `SHA256SUMS` 的
摘要。使用与候选基线相同的受信仓库和干净的隔离环境，禁止使用生产 Docker、云端凭据或客户数据。
检查磁盘空间、JDK、Python 依赖、Node、Docker 和编译缓存，按[项目命令](../../AGENTS.PROJECT.md)
在每次 `clean` 前导出报告。示例中的输出文件都必须是新文件，不能覆盖上轮证据。

```sh
python .github/scripts/check_test_reports.py --mode unit --evidence "$PROOF/unit.json"
# 执行完整的 Testcontainers 构建后再运行下一行
python .github/scripts/check_test_reports.py --mode integration --coverage --base "$BASE" --evidence "$PROOF/integration.json"
python -u lucidx-deploy/release/rehearse_clean.py --package "$PACKAGE" --checksums-sha256 "$TRUSTED_SHA256" --report "$PROOF/clean-build.json"
```

`rehearse_clean.py` 先验证整包，随后计时。本地无检出克隆的基准提交必须匹配，在空目录逐文件校验
`source.zip`，检查已经安装的 Python 依赖，重新编译并启动八容器、登录、刷新和登出。
从克隆开始到冒烟结束必须少于 1,800 秒，另核对可执行 JAR 的实际依赖。
允许复用工具、Maven、npm、Docker 层及签名软件包缓存，必须披露缓存条件。
本地快照结果不能证明远端新标签或无缓存环境已通过。

完整的本地证据目录包含以下文件。首次汇总由验收执行人从受控记录生成，独立复核人核对原始来源。

| 证据 | 来源与必备约束 |
| --- | --- |
| `commands.json` | `checksumsSha256` 绑定交付包。`jobs` 的键见 [JOBS](../../lucidx-deploy/release/verify_local.py)，每条含脱敏命令 `command`、整数 `exit`、原始日志摘要 `logSha256`。同时归档起止时间、批次和序号。压测保留 `runId`，诊断和失败放入 `priorAttempts` |
| `unit.json`、`integration.json`、`clean-build.json` | 前述命令的结果。归档前检查所有模块、XML 摘要和计数。不同构建模式的用例数不得相加 |
| `kubernetes.json`、`recovery.json` | [三节点集群](../ops/KUBERNETES.md)含独立样例的 `--stock` 演练，以及[备份恢复](../BACKUP_RESTORE.md)的 `--report` 输出 |
| `stock.json`、`oci/lucidx-stock.tar`、`sbom/lucidx-stock.cdx.json` | 用独立生成的 Stock JAR 和同一修订号构建。在专用证据目录通过 `supply.export` 的 `sample` 参数生成归档、清单和扫描记录。保留其依赖许可清单。标准五镜像包不含 Stock |
| `performance/` | [性能门禁](../../lucidx-deploy/perf/README.md)使用的七个报告，以及由 `check_performance.evaluate` 计算的 `index.json`。单独归档失败和诊断，正式检查重算两套基线 |

为证据目录逐个记录文件的 SHA-256，使用小写十六进制摘要、两个空格和斜杠分隔的相对路径，每行一条。
`SHA256SUMS` 自身不参与。核准后执行以下只读检查。

```sh
python lucidx-deploy/release/verify_local.py --package "$PACKAGE" --evidence "$PROOF"
```

脚本交叉比对部署和恢复所用镜像、OCI 层、软件清单、压测 JAR 与重建源码。相同命令的每轮冷启动混合压测
都要带 `runId`，与 `performance/index.json` 中的 `runs.mixed.id` 或 `performance/attempts/index.json` 的
`runs` 逐项对应。工具单列达标与未达标次数，复验其他成功轮次，遗漏失败记录或将其改成诊断会被拒绝。
通过只说明本地记录符合自动检查。
它不能认证记录的签发人、日志来源、客户签署或远端环境，也不会修改发布状态。

## 流水线

[delivery.yml](../../.github/workflows/delivery.yml)只支持手动调度。以下为外部执行的先决条件，未配置时保持阻塞。

1. 站点管理员确认私有仓库、包可见性、受保护 release 标签和四个受保护环境
   `private-candidate`、`staging`、`canary`、`production`。配置独立审批人、禁止自审和未授权绕过，
   要求相应标签保护规则。核实当前托管方案支持[环境审批](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)。
   若无可用审批能力，不得开放部署凭据或启动生产流程。
2. 输入上一批准版本的完整祖先提交作为覆盖率基线。复用 [CI](../../.github/workflows/ci.yml)
   中全部七个质量任务，任何跳过或失败都会阻塞后续。后端单测和集成报告只上传脱敏 JSON，
   不上传包含机器属性、控制台输出的 Surefire 目录或带源码的 JaCoCo 站点。失败时保留可解析的计数并标记
   `passed=false`，仍以非零状态退出。报告缺失或损坏时任务也会失败。
   仅候选环境具有包写权限，确认独立私有仓库及单写者策略后才设置 `LX_PRIVATE_PACKAGES` 为 `confirmed`。
   工作流重新使用集成测试产出的 JAR，构建前端和镜像，通过门禁后才允许上传私有候选。
   标签为 `sha-<完整提交>`。遇到已存在标签或无法明确判断时停止。
   重新按远端 digest 拉取并校验镜像 ID。部分推送中断时冻结该批次并手工核对，不自动覆盖或删除。
3. 站点按[Kubernetes 手册](../ops/KUBERNETES.md)完成首次安装与入口分流。
   各环境分别设置 `LX_CONTEXT`、`LX_PROBE_ORIGIN` 与受保护的 `LX_KUBECONFIG_B64`、`LX_SITE_B64`、
   `LX_PROBE_TENANT`、`LX_PROBE_USER`、`LX_PROBE_PASSWORD`。前两个受保护文件使用 Base64 仅用于传输，
   仅允许受信来源，站点策略禁止任意外部凭据插件。只给部署作业到对应 API 和合成租户入口的访问权。
   默认作业使用托管 Linux 执行器，私网站点需预先批准网络通道或替换成受控的一次性执行器，禁止公开管理接口。
4. staging 冒烟成功后，独立审批人验证当前候选的全部证据。
   灰度与生产分别批准，分别提供受保护的 `LX_APPROVAL_B64` 和独立维护的 `LX_APPROVAL_SHA256`。
   灰度采用预配置独立命名空间，路由队列和放量比例由站点控制。
   生产审批前核对灰度报告、错误与审计趋势及上一版摘要。入口失败自动尝试逆序回退，仍然判当前发布失败。
5. 执行人将 `distribution`、`deployment-receipt` 和各环境的 `rollout.json` 交受控档案系统，
   流水线暂存 14 天。客户交付还需经[授权和支持复核](ENTITLEMENTS.md)，自动化不向客户发件。

### Go / No-Go 判定

审批 JSON 的顶层字段为 `version`、`commit`、`sourceSha256`、`imagesSha256`、`checksumsSha256` 和 `checks`。
前五项必须匹配本次 `promotion.json`。每个检查项须有独立审批的 `status` 和 `evidenceSha256`，
分别记录结论与脱敏证据摘要。下表的全部项目均须获批。哈希仅用于完整性校验，
审批人的身份、证据真实性、时间和授权范围由独立审批系统及环境审查人核实。

| 记录键 | 审核证据 |
| --- | --- |
| `regression`、`isolation`、`authMultiInstance` | 全矩阵退出码、零跳过、真实数据库、两实例互验、越权拒绝和权限边界 |
| `codegen`、`cleanStart` | 新业务域生成、二次无差异、干净克隆 30 分钟内登录 |
| `performance` | 相同 JAR、两套基线、混合与限流、JFR、流式响应及至少 30 分钟持续负载 |
| `backupRestore`、`upgradeRollback`、`kubernetes` | 新库恢复、配置回读、升级回退、PDB、HPA 与连接预算 |
| `security`、`legal`、`support`、`staging` | 安全与供应链、第三方通知和再分发、授权与支持、真实 staging 冒烟 |
| `customerPilot` | 至少一个经授权真实客户的范围、验收记录、失败项关闭和独立签署凭据。不得使用本地演练替代 |

[decision.py](../../lucidx-deploy/release/decision.py)仅接受正式版本和精确绑定本批制品的独立审批记录，
缺项、未通过、快照、RC、变更的清单或版本都阻断放量。**本地验收无权解除客户试点阻塞**。
