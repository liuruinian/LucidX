# LucidX 供应链、许可证与制品追溯评审

- 日期：2026-12-28
- 状态：静态预检通过，扫描与法律审批待执行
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

- 本机未安装 Syft、Grype、Trivy 或 actionlint，未执行实际镜像/IaC 漏洞扫描。
- 仓库中没有现成的 `distribution/` 或 `evidence/` 交付包，未执行制品级复核。
- 未运行 GitHub 托管执行器，未连接注册表、Kubernetes 集群或客户环境。
- 许可证清单和 SBOM 是供应链输入，不构成法律确认；独立许可证审查仍未完成。

## 4. 本轮验证结果

| 检查 | 结果 |
| --- | --- |
| 供应链预检 | `check_supply_chain.py` 通过；7 项专项测试通过 |
| 工具可用性负向验证 | `--require-tools` 按预期失败，明确列出缺少 `syft`、`grype`、`trivy`、`actionlint` |
| 全量脚本测试 | 285/285 通过 |
| Ruff | 全仓 lint 与格式检查通过，151 个文件已格式化 |
| YAML | 风格与契约检查通过 |
| 文档治理 | 通过 |
| Markdownlint | 60 个文件，0 问题 |
| 秘密扫描 | 1744 个文件，0 违规 |
| 依赖锁定 | npm、Python、PowerShell 工具链完整性检查通过 |
| 差异检查 | `git diff --check` 通过 |

上述结果不改变 No-Go 结论，也不代表已执行实际漏洞扫描、许可证审批或客户试点。

## 5. 后续动作

1. 在经授权的 Linux 执行器安装固定版本扫描工具，刷新公开漏洞库并执行本地镜像扫描。
2. 生成交付包与证据目录，运行 `check_supply_chain.py --package ... --evidence ...` 和 `verify_local.py`。
3. 由独立人员复核 High/Critical 与 Secret 结果、许可证待复核项、SBOM 覆盖和 OCI 摘要。
4. 在受保护流水线完成候选、staging、canary 与 production 审批；未取得客户试点签署前保持 No-Go。
