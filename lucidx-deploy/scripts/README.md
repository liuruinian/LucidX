# 部署与运维脚本说明

Owner: LucidX 项目维护者

本目录放开发、运维、发布和隔离验收入口。Python 是跨平台业务逻辑的唯一实现，PowerShell 只做 Windows 参数适配和环境加载。

## 安全边界

- 默认只操作新建的隔离环境，禁止连接共享或生产数据库执行写入测试。
- 凭据从环境变量、Secret 文件或密钥管理系统注入，不写入仓库和命令行。
- 破坏性操作必须显式传参，并提供预览或 dry-run 能力。
- 脚本必须处理超时、退出码和子进程清理，不得静默忽略关键失败。

## 统一入口

```powershell
python lucidx-deploy/scripts/lucidx.py --help
python lucidx-deploy/scripts/lucidx.py stack smoke
python lucidx-deploy/scripts/lucidx.py quickstart verify
python lucidx-deploy/scripts/lucidx.py nacos verify
```

## 脚本清单

| 脚本 | 用途 |
| --- | --- |
| `lucidx.py` | 跨平台统一入口，分发到现有 Python 工具 |
| `build_images.py` | Maven、前端与容器镜像构建的跨平台实现 |
| `quickstart.py` | 本地栈、镜像和隔离验收 |
| `run_local_stack.py` | 四服务、PostgreSQL、Redis 和浏览器回归 |
| `local_engine.py` | 本地 Compose 与容器引擎适配 |
| `runtime_lock.py` | 隔离构建上下文与运行时锁 |
| `ops_nacos.py` | Nacos 配置发布与回读 |
| `cloud.py` | 云端部署入口 |
| `pg_archive.py` | PostgreSQL 归档与恢复辅助 |
| `prepare_extensions.py` | 可选扩展构建准备 |
| `rehearse_recovery.py` | 恢复演练 |
| `verify_production.py` | 生产配置缺失时的拒绝启动验证 |
| `verify_extensions.py` | 可选扩展矩阵与端到端验证 |
| `verify_extension_edge.py` | 扩展边缘路由验证 |
| `Build-LxImages.ps1` | Windows 镜像构建薄包装 |
| `Clean-LxWorkspace.ps1` | Windows 工作区清理薄包装 |
| `Deploy-LxCloud.ps1` | Windows 云端部署薄包装 |
| `LxBuild.ps1` | PowerShell 共享 Maven 工具函数 |
| `Run-LxService.ps1` | Windows 单服务运行薄包装 |
| `Test-LxHealth.ps1` | Windows 健康检查薄包装 |
| `Test-TextEncoding.ps1` | Windows 文本编码检查薄包装 |

新增脚本时先判断是否属于本目录；CI 专属检查放在 `.github/scripts`，发布专属工具放在 `lucidx-deploy/release`，性能工具放在 `lucidx-deploy/perf`。
