# CI 脚本说明

Owner: LucidX 项目维护者

本目录只放 CI 门禁、仓库策略检查及其单元测试，不承载产品业务逻辑。

## 约定

- 脚本必须可在 CI 中重复执行，并返回非零退出码表示失败。
- Python 工具链由 `.github/requirements.in` 声明、`.github/requirements.txt` 锁定全量版本与 SHA-256；npm 使用 `package-lock.json` 与 `npm ci --ignore-scripts`；PowerShell 模块先保存再按文件哈希校验后加载。
- Maven 调用必须使用仓库 Wrapper，不依赖开发机全局 `mvn`。
- 禁止记录密钥、完整日志、生产数据或用户凭据。
- 新增检查必须同时新增 `test_*.py` 单元测试。

## 主要入口

| 脚本 | 职责 |
| --- | --- |
| `check_baseline.py` | 版本、模块、文档与 Nacos 配置契约 |
| `check_build_policy.py` | 模块依赖方向、Starter 隔离与 Enforcer 策略 |
| `check_pom_style.py` | POM 版本、作用域顺序、BOM 导入和过期描述 |
| `check_docs_governance.py` | 计划元数据、脚本 README owner 和本地链接 |
| `check_java_comments.py` | Java 历史阶段、AI 痕迹和无工单 TODO/FIXME |
| `check_script_inventory.py` | 部署脚本是否全部登记到目录 README |
| `test_dict_readability.py` | 字典域公共 API 与关键规则注释样板回归 |
| `check_yaml_style.py` | YAML 解析、重复键、格式、键顺序和环境变量目录 |
| `resolve_change_base.py` | 为变更门禁解析默认分支合并基点 |
| `check_generated_artifacts.py` | 生成模板、golden 和独立服务漂移 |
| `check_test_reports.py` | 必需测试套件、跳过项和覆盖率门禁 |
| `check_secrets.py` | 工作区和暂存区秘密扫描 |
| `check_dependency_locks.py` | npm、Python 与 PowerShell 工具依赖的锁文件、完整性和安装方式 |
| `check_supply_chain.py` | 供应链工具哈希、受保护交付接线、工具可用性与制品复核入口 |

## 本地验证

```powershell
python -m pip install --require-hashes -r .github/requirements.txt
python -m unittest discover -s .github/scripts -p "test_*.py"
python .github/scripts/check_dependency_locks.py
python .github/scripts/check_supply_chain.py
python .github/scripts/check_pom_style.py --base HEAD
python .github/scripts/check_docs_governance.py --base HEAD
python .github/scripts/check_java_comments.py
python .github/scripts/check_script_inventory.py
python .github/scripts/check_yaml_style.py
python -m yamllint -c .yamllint.yml --format parsable .
```
