# 部署与值班入口

首版范围为 Linux amd64 容器、PostgreSQL 16、ROW。先读[发布说明](../RELEASE_NOTES.md)确定版本和已知风险。
操作前确认目标、授权、维护窗口、值班人和独立回退点。本文的外部操作只适用于已获准的目标。
首次使用先在独立目录执行本地验收。

## 本地体验

仓库根目录需要 JDK 21、Python 3.11+、Node 22.12+、npm、Docker Compose v2 和 BuildKit。
Docker 使用本机 Unix socket 或 Desktop 命名管道。关闭当前目录的 Vite 后操作，保留 Maven、npm 和镜像缓存。
`verify` 和 `up` 默认会重新构建当前目录的后端与前端，前端 `npm ci` 会重建依赖目录。

```sh
python -m pip install --require-hashes -r .github/requirements.txt
docker info
python lucidx-deploy/scripts/quickstart.py verify
```

1. 命令安装父 POM 和 BOM，执行单元测试和打包，再构建前端及五个镜像。运行库补丁按
   [Alpine 锁文件](../../lucidx-deploy/docker/alpine-3.24-amd64.lock.json)校验，镜像内离线检查签名。
   无外网时先在可信主机准备相同版本的工具、依赖、基础镜像和清单中的全部包，用 `LX_APK_DIR` 指定缓存。
2. 每次随机创建独立项目、内部网络和临时凭据。PostgreSQL、单节点 Redis、Nacos 和四个 Java 服务无宿主机端口，
   只经前端回环端口访问。开发凭据会出现在本机容器配置中，请勿使用共享守护进程、保存容器检查输出或使用真实数据。
3. 看见七个配置项回读、八个服务健康、登录、拒绝、刷新和退出通过且进程退出 0 后，验收项目及数据卷已自动清理。
   使用已构建的本地镜像时可追加 `--built-tag` 和实际标签。记录此类耗时时必须与包含构建的耗时区分。
4. 手动体验用 `python lucidx-deploy/scripts/quickstart.py up`。交互输入 12～72 个 UTF-8 字节的临时口令，
   登录输出地址，租户 `platform`，账号 `admin`。结束时先核对项目名及数据去留。下列命令**会删除该体验项目及卷**。

```sh
python lucidx-deploy/scripts/quickstart.py down --project "$LX_DISPOSABLE_PROJECT"
```

时间从干净目录准备开始，到登录验证完成为止。记录工具、缓存状态、源文件摘要和耗时。超出 30 分钟或任一步失败均阻塞验收。

## Nacos 配置

使用 [ops_nacos.py](../../lucidx-deploy/scripts/ops_nacos.py) 管理独立的七个 Data ID。
Nacos 3 管理入口 `NACOS_ADMIN_ORIGIN` 只含 HTTPS 站点和可选端口，禁止包含路径、查询参数和凭据。
应用连接使用独立的 `NACOS_SERVER_ADDR`。事先创建命名空间、组和最小权限账号。
由受控环境向进程提供 `NACOS_USERNAME`、`NACOS_PASSWORD`、`NACOS_CONFIG_NAMESPACE` 和 `NACOS_GROUP`。
禁止将密码写入发布参数或模板。模板保留占位符，按站点审查 Redis 模式、数据库和外部地址。

```powershell
pwsh -File lucidx-deploy/nacos/Publish-NacosConfig.ps1 -WhatIf
```

- 空组初装才用 `-Bootstrap`。中途失败先检查七个键的实际内容，隔离未完成的组。禁止覆盖已有键。
- 已有版本先取得该组发布锁，暂停控制台及其他流水线写入。
  执行 `pwsh -File lucidx-deploy/nacos/Publish-NacosConfig.ps1 -Before $env:LX_NEW_SNAPSHOT`。
  快照必须是受控目录下的新路径。自定义七份模板可追加 `-ConfigDir`。脚本校验业务状态、内容和回读，
  发生冲突时停止，尽量补偿本次写入。跨键没有原子事务。
- 每次发布都用[备份手册](../BACKUP_RESTORE.md)的 `verify` 复核七个键和应用生效状态。
  若存在未恢复的键，继续冻结写入，人工逐键比对原快照与现值。禁止直接重放以覆盖他人变更。

## 生产 Compose

[生产模板](../../lucidx-deploy/docker-compose.saas.yaml)只管理平台服务与前端。由现场提供具备备份策略的
PostgreSQL、Redis、Nacos、对象存储、APISIX、TLS 和内部网络。禁止使用开发种子和体验账号。
先按[签名密钥与安全配置](../implementation/security.md)验证轮换和下游验签。

1. 在受限目录复制 [cloud.env.example](../../lucidx-deploy/cloud.env.example)。按站点填非敏感参数，
   将五个 `*_REPO` 和 `*_DIGEST` 分别填为仓库名和 64 位小写摘要。用仓库回读的 manifest 摘要。
   不可用 Docker image ID 或离线 tar 校验值替代。
2. 密钥管理系统提供 `*_FILE` 绝对路径。普通密钥文件为单值、无换行，JWK Set 只给 Auth。
   保留模板中相应明文密钥变量为空。检查宿主机及容器内可读权限、只读挂载和备份权限。
   验证 Redis 持久化、重放、故障切换和审计对账后才能声明 `AUDIT_REDIS_DURABILITY_CONFIRMED`。
3. `LX_ENTRY_NETWORK` 指向已有入口网络。APISIX 接入前端 8088 和经审查的 Gateway 8080 路由。
   站点层限制访问来源、可信代理、跳转地址和跨域。只向公网发布批准的 HTTPS 路径。
4. 运行预检。确认当前 Docker 上下文和回退点，复核变更单后才可去掉 `-Plan` 拉取和升级。
   预检只解析和检查配置，不能证明托管服务、DNS、鉴权和证书已可用。

```powershell
pwsh -File lucidx-deploy/scripts/Deploy-LxCloud.ps1 -EnvFile $env:LX_CLOUD_FILE -Plan
```

首次上线预先准备合规的管理身份。完成[升级烟测](../UPGRADE.md)后再切流。
后续查阅 [Kubernetes](KUBERNETES.md)、[故障排查](INCIDENTS.md)、[回退](../ROLLBACK.md)和[备份](../BACKUP_RESTORE.md)。
