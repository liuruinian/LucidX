# LucidX 供应链、许可证与制品追溯评审

- 日期：2026-12-29（初检：2026-12-28）
- 状态：风险修复复扫完成；High/Critical 与 OGNL Medium 已清零，商业发布仍为 **No-Go**
- 适用范围：依赖工具、镜像、SBOM、许可证清单、OCI 制品与受保护交付
- 发布边界：商业发布继续为 **No-Go**

## 1. 现有控制

| 领域 | 现有控制 | 证据入口 |
| --- | --- | --- |
| 工具获取 | Syft、Grype、Trivy、actionlint 固定版本与 SHA-256，HTTPS 下载后校验 | [install-supply.sh](../../.github/scripts/install-supply.sh) |
| 交付接线 | 普通 CI 执行静态预检；受保护交付安装工具后检查可用性，再刷新数据库、构建和扫描 | [delivery.yml](../../.github/workflows/delivery.yml) |
| SBOM 与许可证 | CycloneDX SBOM、开发依赖覆盖、声明许可证与 `needsReview` 清单 | [supply.py](../../lucidx-deploy/release/supply.py) |
| 漏洞与 Secret | High/Critical 阻断，Secret 发现直接失败，扫描对象绑定镜像 ID | [supply.py](../../lucidx-deploy/release/supply.py) |
| OCI 与载荷 | 校验 manifest、config、层摘要、平台、修订号和实际 JAR/前端文件 | [supply.py](../../lucidx-deploy/release/supply.py) |
| 本地证据 | 交叉核对交付包、测试报告、性能、恢复、Kubernetes 与镜像摘要 | [verify_local.py](../../lucidx-deploy/release/verify_local.py) |
| 独立审批 | 安全、法律、支持、staging 与客户试点分别绑定制品摘要 | [decision.py](../../lucidx-deploy/release/decision.py) |

## 2. 新增本地预检

`check_supply_chain.py` 提供不依赖 Docker 和扫描器的失败关闭预检：

```sh
python .github/scripts/check_supply_chain.py
python .github/scripts/check_supply_chain.py --require-tools
python .github/scripts/check_supply_chain.py --package "$PACKAGE" --evidence "$PROOF"
```

检查内容包括工具版本与哈希、受保护环境和审批门禁、扫描顺序、工具可用性，以及可选制品复核。
静态预检通过只说明仓库接线和锁文件未被破坏，不产生新的漏洞扫描或法律结论。

## 3. 本轮执行边界

- 使用固定 RepoDigest 的官方容器镜像：Syft 1.58.0、Grype 0.124.0、Trivy 0.77.0、actionlint 1.7.12。
- 扫描范围为前端锁文件、四个可执行 JAR、五个本地镜像、Kubernetes/Compose/Dockerfile 配置和源码 Secret。
- Grype 漏洞库构建时间为 `2026-12-28T06:27:11Z`；五个镜像使用同一持久化数据库复扫。
- Trivy 漏洞库下载成功，但 Windows 绑定目录未落盘；镜像漏洞证据使用 Grype，Trivy 用于 IaC 和 Secret。
- 本地证据保存在 `.tmp/verification/supply-chain-2026-12-29/`，包含 `scan-summary.json` 与 `SHA256SUMS`。
- 修复后证据保存在 `.tmp/verification/supply-chain-remediation-2026-12-29/`，包含 `remediation-summary.json` 与 `SHA256SUMS`。
- 仓库中没有现成的 `distribution/` 或 `evidence/` 交付包，未执行制品级复核。
- 未运行 GitHub 托管执行器，未连接注册表、Kubernetes 集群或客户环境。
- SBOM 和许可证清单是供应链输入，不构成法律确认；独立许可证审查仍未完成。

## 4. 本轮验证结果

| 检查 | 结果 |
| --- | --- |
| Maven package | 36/36 模块成功 |
| actionlint | 1.7.12 通过 |
| SBOM | 前端锁文件 126 个组件；四个 JAR 为 220/189/193/210；五个镜像为 724/1517/1486/1490/1507 |
| JAR Grype | frontend/Auth/BFF/Gateway 0；System 1 个 Medium |
| 镜像 Grype | frontend 0；Auth/BFF/Gateway 各 40；System 41 |
| Trivy IaC | 109 项：Critical 1、High 21、Medium 34、Low 53 |
| Secret | 8 个源码范围和 5 个镜像均为 0 |
| 许可证初筛 | 130 个唯一条目待复核：90 个缺失声明，40 个含 copyleft/未知/OFL 等表达式 |
| 证据完整性 | 27 份核心 JSON 可解析；69 个证据文件写入 SHA-256 清单 |

### 4.1 漏洞

- **High**：Auth/BFF/Gateway/System 基础镜像中的 `sqlite-libs@3.54.1-r1` 命中 `CVE-2026-154739`、`CVE-2026-154740`，Grype 数据库未给出修复版本。JAR 扫描未发现对应 Java 组件，来源为基础镜像 OS 包，但仍属于镜像攻击面。
- **Medium**：System 中的 `ognl@3.4.4` 命中 `GHSA-crwc-vw2r-qr6m`，修复版本为 `3.4.13`。已确认 MyBatis 3.5.20 内嵌 OGNL 3.4.18，但尚未修改生产 POM。
- **Medium/Low**：四个服务镜像还包含 `coreutils@9.11-r0`、`libexpat@2.10.0-r0`、`sqlite-libs@3.54.1-r1` 和 `gnupg@2.4.9-r1` 的匹配；其中 `libexpat` 可由 `2.11.0-r0` 修复。
- frontend 镜像未发现 Grype 匹配。

### 4.2 配置与 IaC

- **Critical**：`lucidx-deploy/apisix-cluster/05-ingress-controller.yaml:22` 的 ClusterRole 允许 `secrets` 的 `get/list/watch`。APISIX Ingress Controller 可能需要读取 TLS Secret，但当前 ClusterRole 权限范围需要独立复核；确认前按 Critical 阻塞。
- **High 21 项**：`KSV-0014` 8 项（根文件系统未只读）、`KSV-0118` 12 项（默认安全上下文）、`DS-0025` 1 项（`apk add` 缺少 `--no-cache`）。
- `DS-0025` 是误报候选：当前命令使用 `apk --no-network add /patch/*.apk` 安装本地 APK，不下载索引；须由评审人确认后再决定是否做规则级豁免。
- 其余 Medium/Low 涉及 etcd TLS 与客户端认证、容器能力、seccomp、可信镜像仓库和敏感 ConfigMap，需要按示例集群基线整改。

### 4.3 Secret 与许可证

- 源码 Secret 扫描覆盖 `.github`、`lucidx-deploy`、`lucidx-services`、`lucidx-common`、`lucidx-starters`、`lucidx-tooling`、`lucidx-fe/src` 和 `lucidx-fe/e2e`，结果为 0。
- 五个镜像的 Secret 扫描结果均为 0。
- 130 个许可证待复核条目包括 OFL 字体、Alpine GPL/LGPL 包、Jakarta Mail、Logback、Javassist，以及 Syft 未识别声明的 gRPC、Kotlin、MyBatis-Plus 和 LucidX 模块。该结果只表示需要法律复核，不直接判定违规。

### 4.4 风险修复与复扫

- 服务镜像移除构建期 GnuPG、SQLite 和 coreutils，APK 锁升级 `libexpat` 至 `2.11.0-r0`；四个 JAR 和五个镜像的 Grype 匹配均为 0。
- BOM 显式管理 MyBatis `3.5.20`，System 不再引用 MyBatis `3.5.19`；System 及依赖模块 Maven test 成功（528 项执行，0 失败，0 错误，35 跳过）。
- APISIX 六份工作负载补齐非 root、只读根文件系统、`RuntimeDefault` seccomp 和能力裁剪；Secret 读取收窄到 apisix 命名空间 Role，Leader Election 移除 ConfigMap 写权限，APISIX 配置改为 Secret 挂载。
- Dockerfile 的 `apk add` 增加 `--no-cache`。Trivy 复扫为 0 Critical、0 High，剩余 9 Medium、5 Low。
- 五个 remediation 镜像的 Trivy Secret 扫描均为 0；许可证待复核条目由 130 降至 96（79 个缺失声明、17 个含 copyleft/未知表达式）。
- 修复后 37 个证据文件写入 SHA-256 清单；`remediation-summary.json` 记录镜像 ID、tar 摘要、SBOM、漏洞、Secret 与 IaC 结果。

## 5. 发布判定

当前保持 **No-Go**：High/Critical 与 OGNL Medium 已清除，但仍有 9 个 IaC Medium、5 个 Low、96 个许可证待复核条目，且尚未完成制品级复核和独立审批。
本地扫描通过只证明本次授权范围内的证据已生成，不代表安全、法律、客户试点或发布审批通过。

## 6. 后续动作

1. 独立复核剩余 9 个 IaC Medium 与 5 个 Low，重点确认命名空间 Secret 读取、Trivy 默认仓库白名单和 etcd TLS/HEALTHCHECK 策略。
2. 由法律人员复核 96 个许可证条目，补齐第三方通知、再分发义务和批准记录。
3. 在受保护 Linux 执行器重新执行完整供应链扫描，生成交付包后运行 `check_supply_chain.py --package ... --evidence ...` 和 `verify_local.py`。
4. 完成独立安全、法律、支持、staging 与客户试点审批；未取得客户试点签署前保持 No-Go。
