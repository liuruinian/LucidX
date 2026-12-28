# 文档归档

本目录保存已完成计划、历史设计规格和旧技术方案，仅用于追溯，不作为当前实施入口。当前规范以 [docs/README.md](../README.md) 和 [工程整改基线](../standards/remediation-baseline.md) 为准。

## 已完成计划

| 文档 | 状态 | 说明 |
| --- | --- | --- |
| [Phase A 安全与可靠性](plans/2026-12-24-lucidx-phase-a-safety-reliability.md) | 已完成 | 会话撤销、文件 I/O 事务边界、租户写入与资源治理 |
| [Phase B 体验与可访问性](plans/2026-12-24-lucidx-phase-b-experience-accessibility.md) | 已完成 | 管理后台体验、键盘操作与 WCAG 2.2 AA |
| [Phase C 运维与开发者闭环](plans/2026-12-24-lucidx-phase-c-operations-developer-closure.md) | 已完成 | API Key、审计归档、开发者门户、通知与文件管理 |
| [Phase D 企业扩展与试点准备](plans/2026-12-28-lucidx-phase-d-enterprise-extension-pilot.md) | 已完成 | 企业扩展契约、ADR 与试点验收清单 |
| [工程治理门禁](plans/2026-12-28-lucidx-engineering-governance-gates.md) | 已完成 | POM、YAML、Python、PowerShell、Markdown 与文档门禁 |
| [POM/YAML 全量治理](plans/2026-12-28-lucidx-pom-yaml-full-governance.md) | 已完成 | POM 排序、版本收敛与生成模板对齐 |
| [Java 注释卫生](plans/2026-12-28-lucidx-java-comment-hygiene.md) | 已完成 | 历史痕迹、AI 痕迹与 TODO/FIXME 门禁 |
| [文档与脚本收口](plans/2026-12-28-lucidx-docs-script-consolidation.md) | 已完成 | 文档导航、历史归档、统一脚本入口与脚本清单门禁 |
| [Python Ruff 全量治理](plans/2026-12-28-lucidx-python-ruff-governance.md) | 已完成 | Python 全仓 lint/format 债务清理与 CI 全量门禁 |
| [字典域可读性样板](plans/2026-12-28-lucidx-dict-readability-pilot.md) | 已完成 | 公共 API Javadoc、领域不变量、锁与修订令牌说明样板 |
| [代码生成模板可读性对齐](plans/2026-12-28-lucidx-codegen-readability.md) | 已完成 | 20 个 FreeMarker 模板统一 Javadoc，Asset 生成物与 golden 同步，独立服务真实数据库验证通过 |
| [旧技术实施方案](plans/LucidX-企业级SaaS多租户微服务快速开发平台技术实施方案.md) | 历史方案 | 保留早期架构与实施路径，具体现状以当前代码和文档为准 |

## 历史规格

- [LucidX SaaS 平台成熟化设计](specs/2026-12-24-lucidx-saas-maturity-design.md)：阶段 A–D 的历史设计输入，阶段结果见实施记录。
