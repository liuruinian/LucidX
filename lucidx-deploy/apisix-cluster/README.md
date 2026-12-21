# APISIX 3.21 高可用集群（Kubernetes / etcd 三节点）

> 仅用于本地隔离集群，包含未加密 etcd 与匿名只读 Grafana，禁止对公网暴露。安装仓库 `.github/requirements.txt` 里的 PyYAML，使用受控环境分别注入 `APISIX_ADMIN_KEY`、`APISIX_DASHBOARD_PASSWORD`、`APISIX_DASHBOARD_SECRET`、`GRAFANA_ADMIN_PASSWORD`。每项使用独立随机值，32～96 个无填充 base64url 字符。可先运行 `python inject_secrets.py --check` 离线验证。`deploy.ps1` 通过标准输入写入 Secret。请勿直接 apply 密钥模板。APISIX 在[加载配置时替换环境变量](https://apisix.apache.org/docs/apisix/profile/)。旧版曾将口令存入 ConfigMap，升级前应轮换并清理旧 ConfigMap 及历史副本。

在本地 kind 集群（Docker Desktop，3 节点，v1.31.1）上以纯 YAML 方式部署 Apache APISIX **3.21.0** 高可用集群：
3 副本数据面 + 3 节点 etcd 集群 + Dashboard + APISIX Ingress Controller 2.2.0。
**已在当前集群实际部署并验证通过（含「杀 Pod 零失败」演练）。**

## 架构

```
                       ┌───────────── Service: apisix-gateway (9080/9443) ─────────────┐
 宿主机 port-forward   │                                                               │
 localhost:9080 ──────┤   apisix-xxx（3 副本 Deployment，无状态，可任意扩缩）           │
 localhost:9180 ──────┤   :9080 网关  :9443 网关 TLS  :9180 Admin  :9091 指标            │
 localhost:9000        └───────────────┬───────────────────────────────┬───────────────┘
                                       │ 只读订阅配置                   │ Admin API 写入
                                       ▼                               │
                       Service: etcd-client (2379)                     │
                            │                                          │
              ┌─────────────┴──────────────┐                           │
              │  etcd-0  etcd-1  etcd-2    │  ← StatefulSet 3 节点      │
              │  PVC 1Gi × 3（Raft 数据）  │     quorum 容忍 1 挂     │
              └────────────────────────────┘                           │
                                                                       │
   ┌──────────────────────────────┐        ┌───────────────────────────┴──────────────┐
   │ apisix-dashboard (1 副本)     │        │ apisix-ingress-controller (2 副本)        │
   │ :9000 直连 etcd 读写配置      │        │ manager + adc 边车，leader 选举            │
   └──────────────────────────────┘        │ 把 Ingress / ApisixRoute 翻译成 APISIX 配置│
                                           └──────────────────────────────────────────┘
   ┌──────────────────────────────┐        ┌────────────────────────────────────────┐
   │ prometheus (1 副本) :9090     │◄───────┤ APISIX :9091 /apisix/prometheus/metrics│
   │ DNS SD 按 Pod 抓 3 个实例     │        │ （DNS SD 走 apisix-metrics-headless）     │
   └───────────┬──────────────────┘        └────────────────────────────────────────┘
               │ datasource
   ┌───────────┴──────────────────┐
   │ grafana (1 副本) :3000       │  ← iframe 嵌入 Dashboard「仪表板」页
   │ 大盘由 ConfigMap provision    │
   └──────────────────────────────┘
```

- **配置只有一份**：全部落在 etcd，APISIX 只订阅不存储，改配置不用重启数据面。
- **谁有状态**：只有 etcd（3 节点 Raft + PVC）。APISIX、Dashboard、IC 都是无状态。
- **为什么数据面用 Deployment 而不是 DaemonSet**：本机只有 2 个可调度节点（control-plane 带
  `NoSchedule`），DaemonSet 只能出 2 个实例且实例数被节点数绑死；Deployment 稳定 3 个实例，
  还能随时 `scale` 做演练。
- **只有 2 个可调度节点**：3 副本必然是 2+1 分布，副本间反亲和用 `preferred`、
  拓扑分布用 `ScheduleAnyway`，避免第 3 个副本 Pending。

## 目录

| 文件                                      | 说明                                                                                 |
|-----------------------------------------|------------------------------------------------------------------------------------|
| `00-namespace.yaml`                     | 命名空间 `apisix`（删命名空间即回收全部资源与 PVC）                                                   |
| `01-secret.yaml`                        | Admin API 与 Grafana Secret 模板                                                   |
| `02-etcd.yaml`                          | etcd 3 节点 StatefulSet + headless/client Service + PVC + PDB                        |
| `03-apisix.yaml`                        | `config.yaml` ConfigMap + APISIX Deployment(3) + 3 个 Service + PDB                 |
| `04-dashboard.yaml`                     | Dashboard 配置 ConfigMap + Deployment + Service                                      |
| `05-ingress-controller.yaml`            | SA/RBAC + 配置 ConfigMap + Deployment(2, leader-elect) + GatewayProxy + IngressClass |
| `06-nodeport.yaml`                      | 可选：NodePort（31080/31443/31180/31900）                                               |
| `07-demo.yaml`                          | 演示后端 http-echo + 一条 Ingress + 一条 ApisixRoute                                       |
| `08-observability.yaml`                 | Prometheus（DNS SD 按 Pod 抓 3 实例）+ Grafana（datasource/大盘 provisioning）               |
| `grafana/apisix-grafana-dashboard.json` | APISIX 官方 Grafana 大盘（19 个 panel），由 deploy.ps1 打成 ConfigMap                         |
| `grafana/build-dashboard.ps1`           | 从上游重新生成大盘 JSON（替换 `${DS_PROMETHEUS}` → `prometheus`、删除无用变量，全程 UTF-8）               |
| `install-crds.ps1`                      | 拉取并安装 Gateway API 1.6 + apisix.apache.org 共 12 个 CRD（版本写死）                         |
| `load-images.ps1`                       | 镜像站拉取 → retag → 导入 3 个 kind 节点                                                     |
| `deploy.ps1`                            | 一键部署（包含 Secret 安装）                                                            |
| `verify.ps1`                            | 一键自检（`-Drill` 追加高可用演练）                                                             |
| `port-forward.ps1`                      | 常驻端口转发：后台运行、断线自动重连、`-Stop` 停止                                                      |
| `nodeport-proxy.ps1` / `.js`            | 可选：在 kind 网络里跑常驻 TCP 代理，让宿主机用上 NodePort                                            |

## 部署步骤

```powershell
cd g:\K8S_LocalClusterResources\apisix-cluster

# 1. 导入镜像（仅首次；kind 节点看不到宿主机 docker 镜像）
powershell -ExecutionPolicy Bypass -File .\load-images.ps1

# 2. 部署（CRD → namespace → secret → etcd → APISIX → Dashboard → IC → demo）
powershell -ExecutionPolicy Bypass -File .\deploy.ps1

# 3. 自检（-Drill 会额外做「删 1 个 APISIX Pod，流量零失败」演练）
powershell -ExecutionPolicy Bypass -File .\verify.ps1 -Drill
```

## 访问

```powershell
# 常驻端口转发（后台进程 + 断线重连，不受 Ctrl+C / 关窗口影响）
powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Detach
# 停止
powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Stop
```

| 入口         | 地址                                          | 说明                                                                                                                    |
|------------|---------------------------------------------|-----------------------------------------------------------------------------------------------------------------------|
| 网关         | `http://localhost:9080`                     | 需带 `Host: demo.local` 或 `Host: route.local`                                                                           |
| 网关 TLS     | `https://localhost:9443`                    | 默认无证书，配 SSL 后用                                                                                                        |
| Admin API  | `http://localhost:9180/apisix/admin/routes` | 头 `X-API-KEY: <APISIX_ADMIN_KEY>`                                                                       |
| Dashboard  | `http://localhost:9000`                     | `admin` 与 `APISIX_DASHBOARD_PASSWORD`；「系统信息 → APISIX 节点」需 `server-info` 插件，已启用；「仪表板」首次需在「设置」页填 Grafana 地址（见踩坑 18） |
| Grafana    | `http://localhost:3000`                     | `admin` 与 `GRAFANA_ADMIN_PASSWORD`；同时开了匿名只读（`Viewer`），方便 Dashboard iframe 直接嵌入                                                           |
| Prometheus | `http://localhost:9090`                     | 无需登录；`Status → Targets` 能看到 3 个 APISIX 实例                                                                             |

大盘效果（变量有值、面板有数据）：[docs/grafana-panels.png](docs/grafana-panels.png)｜整页：[docs/grafana-panels-full.png](docs/grafana-panels-full.png)

```powershell
# 宿主机验证
curl.exe -H "Host: demo.local"  http://localhost:9080/
curl.exe -H "Host: route.local" http://localhost:9080/
Invoke-RestMethod -Uri 'http://localhost:9180/apisix/admin/routes' -Headers @{ 'X-API-KEY' = $env:APISIX_ADMIN_KEY }
```

**集群内应用接入**：`http://apisix-gateway.apisix.svc.cluster.local:9080`。

### 用 NodePort 访问（可选）

Docker Desktop 的 kind 节点在 WSL2 内网（172.19.0.x），宿主机没有到该网段的路由，
所以 `curl <节点IP>:31080` 一定超时。要用 NodePort 必须加一层代理容器：

```powershell
kubectl apply -f .\06-nodeport.yaml
powershell -ExecutionPolicy Bypass -File .\nodeport-proxy.ps1 -Start   # 起常驻代理
powershell -ExecutionPolicy Bypass -File .\nodeport-proxy.ps1 -Stop    # 停掉
```

代理容器 `apisix-nodeport-proxy` 把宿主机 9080/9443/9180/9000 转发到节点上的
31080/31443/31180/31900。**它和 `port-forward.ps1` 抢同样的宿主机端口，二选一。**

## 关键配置说明

| 项                                             | 值                                                                            | 说明                                                                                            |
|-----------------------------------------------|------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| `deployment.role`                             | `traditional`                                                                | 传统模式，配置存 etcd                                                                                 |
| `deployment.role_traditional.config_provider` | `etcd`                                                                       | 配置来源                                                                                          |
| `deployment.etcd.host`                        | `http://etcd-client.apisix.svc.cluster.local:2379`                           | 走 ClusterIP，不写死 Pod IP                                                                        |
| `deployment.admin.admin_listen`               | `0.0.0.0:9180`                                                               | 3.21 要求 `admin_key` 必须是带 `role` 的对象                                                           |
| `deployment.admin.admin_key`                  | 32 位随机串                                                                      | Pod 从 `apisix-admin` 注入                                                      |
| `apisix.enable_http2`                         | `true`                                                                       | 3.9 起 `ssl.listen[].enable_http2` 已废弃，写了会直接启动失败                                               |
| `plugin_attr.prometheus.export_addr`          | `0.0.0.0:9091`                                                               | 指标端口，Service `apisix-metrics`                                                                 |
| `plugins`                                     | 3.21 默认全量列表 + `server-info`                                                  | 写了 `plugins` 会**整体覆盖**镜像默认列表，所以必须原样抄全（见踩坑 13）                                                 |
| `plugin_attr.server-info.report_ttl`          | `60`                                                                         | 节点信息在 etcd 里的存活秒数，Dashboard 节点下拉就靠它                                                           |
| `lifecycle.preStop`                           | `sleep 10`                                                                   | 删 Pod 时先从 endpoints 摘除再退进程，保证零失败                                                              |
| IC `provider.type`                            | `apisix`                                                                     | 通过 Admin API 写配置（非 standalone）                                                                |
| IC `provider.init_sync_delay`                 | `10s`                                                                        | chart 默认 20m，本地改成 10s 才有演示体验                                                                  |
| Prometheus 采集                                 | `dns_sd_configs` + `apisix-metrics-headless`                                 | 用 headless 才能拿到 3 个 Pod IP；写 ClusterIP 会被负载均衡成 1 个 target                                     |
| per-route 指标                                  | 路由上挂 `prometheus` 插件                                                         | `apisix_http_status` / `bandwidth` / `http_latency` 只在路由/服务开了 prometheus 时才采集，全局规则不生效（见踩坑 21） |
| Grafana `GF_SECURITY_ALLOW_EMBEDDING`         | `true`                                                                       | 不开会被 `X-Frame-Options` 拦住，Dashboard 内嵌不出来                                                     |
| Grafana 匿名角色                                  | `Viewer`                                                                     | Dashboard 的 iframe 不用再登录一次；管理仍用 `GRAFANA_ADMIN_PASSWORD`                                                 |
| Dashboard Grafana 地址                          | 浏览器 `localStorage.GLOBAL_SETTING_GRAFANA_URL`                                | Dashboard 3.0.1 前端只读 localStorage（服务端的 `system_config` 只是镜像），首次需在「设置」页或 DevTools 里存一次         |
| Dashboard CSP                                 | `conf.security.content_security_policy` 里加 `frame-src http://localhost:3000` | 不改的话默认 `default-src 'self'` 会把 Grafana iframe 屏蔽（踩坑 19）；换 Grafana 地址时同步改                      |

## 高可用行为（已实测）

| 场景                                      | 结果                                                                |
|-----------------------------------------|-------------------------------------------------------------------|
| 删除 1 个 APISIX Pod（`-Drill`，边删边打 30 次请求） | **30 成功 / 0 失败**，Deployment 自动补回 3 副本                             |
| etcd 3 个 endpoint `endpoint health`     | 三个全绿，`member list` 3 个 started                                    |
| 3 个 APISIX Pod 逐个直连（Pod IP，绕开 Service）  | 全部 `admin=OK`、`Server: APISIX/3.21.0`                             |
| Ingress / ApisixRoute 声明式路由             | 均由 IC 翻译成 etcd 路由并 200 命中演示后端                                     |
| PDB                                     | APISIX `minAvailable=2`、etcd `minAvailable=2`、IC `minAvailable=1` |
| Prometheus 抓取                           | `up=4 / down=0`（3 个 APISIX + prometheus 自身）                       |
| Grafana                                 | `api/health` = ok，`Apache APISIX` 大盘已在 `APISIX` 目录下 provision 好   |

> 零失败靠两件事：`maxUnavailable: 1` 逐步替换，以及 `preStop sleep 10` 让 kube-proxy
> 先把流量摘走再退进程。没有 `preStop` 时会看到极少数连接被拒（本机实测 2/30）。

## 运维

### 组件与依赖顺序

| 组件                   | 工作负载                                   | 副本    | 位置                  |
|----------------------|----------------------------------------|-------|---------------------|
| etcd（配置存储）           | StatefulSet `etcd`                     | 3     | 链路最底层，**最先起、最后停**   |
| APISIX（数据面）          | Deployment `apisix`                    | 3     | 依赖 etcd             |
| Dashboard            | Deployment `apisix-dashboard`          | 1     | 直连 etcd             |
| Ingress Controller   | Deployment `apisix-ingress-controller` | 2     | 通过 Admin API 写 etcd |
| Prometheus / Grafana | Deployment `prometheus` / `grafana`    | 1 / 1 | 只读指标，不参与流量          |

### 正确停止顺序（保留数据，可随时恢复）

先停「会写配置的」和「接流量的」，最后停 etcd：

```powershell
# 1) 先停 Ingress Controller：避免它在你停服务的过程中持续把 CR 翻译成 etcd 配置
kubectl -n apisix scale deployment/apisix-ingress-controller --replicas=0

# 2) 停数据面（网关彻底不接流量，避免「能接流量但配置改不了」的中间态）
kubectl -n apisix scale deployment/apisix --replicas=0

# 3) 停管理/观测面
kubectl -n apisix scale deployment/apisix-dashboard --replicas=0
kubectl -n apisix scale deployment/prometheus --replicas=0
kubectl -n apisix scale deployment/grafana --replicas=0

# 4) 最后停 etcd（数据已落盘在 PVC 里）
kubectl -n apisix scale statefulset/etcd --replicas=0

# 确认 Pod 全部消失（PVC 仍在，数据不丢）
kubectl -n apisix get pod,pvc
```

> PDB 不会挡住 `scale 0`：PDB 只约束 `drain`/eviction，直接缩容就是删 Pod。
> 只想「停业务不停网关」时，跳过第 2 步即可。

### 正确启动顺序（恢复）

严格按反向依赖来，**etcd 必须最先 Ready**，否则 APISIX 启动时连不上 etcd 会退出并进入 `CrashLoopBackOff`：

```powershell
# 1) etcd 三节点
kubectl -n apisix scale statefulset/etcd --replicas=3
kubectl -n apisix rollout status statefulset/etcd --timeout=300s

# 2) 确认 etcd 集群真的健康（3 个 endpoint 都要 healthy）
$ep='http://etcd-0.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-1.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-2.etcd-headless.apisix.svc.cluster.local:2379'
kubectl -n apisix exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$ep endpoint health

# 3) 数据面
kubectl -n apisix scale deployment/apisix --replicas=3
kubectl -n apisix rollout status deployment/apisix --timeout=300s

# 4) 管理与观测面
kubectl -n apisix scale deployment/apisix-dashboard --replicas=1
kubectl -n apisix scale deployment/apisix-ingress-controller --replicas=2
kubectl -n apisix scale deployment/prometheus --replicas=1
kubectl -n apisix scale deployment/grafana --replicas=1

# 5) 全量自检（含路由、HA、可观测性、per-route 指标）
powershell -ExecutionPolicy Bypass -File .\verify.ps1
```

### 整体重启

两种情形，别混用：

```powershell
# 情形 A：只重启应用层（etcd 不动）—— 配置全在 etcd，滚动重启不丢配置，配合 PDB 不掉流量
kubectl -n apisix rollout restart deployment/apisix
kubectl -n apisix rollout restart deployment/apisix-dashboard deployment/apisix-ingress-controller
kubectl -n apisix rollout restart deployment/prometheus deployment/grafana
kubectl -n apisix rollout status deployment/apisix --timeout=300s

# 情形 B：整个栈重启（含 etcd）= 上面的「停止顺序」→「启动顺序」两段依次执行
#   不建议用 kubectl delete -f .\ 来重启：那会短暂删掉 Service/ConfigMap，中断时间长且没必要
```

### 单组件 / 单节点重启

```powershell
# 数据面滚动重启（零中断：maxUnavailable=1 + preStop 先从 endpoints 摘除）
kubectl -n apisix rollout restart deployment/apisix
kubectl -n apisix rollout status deployment/apisix --timeout=300s

# 只重启一个数据面 Pod（验证 HA 时最常用）：先取第一个 Pod 名，再删它
$victim = (kubectl -n apisix get pod -l app=apisix -o json | ConvertFrom-Json).items[0].metadata.name
kubectl -n apisix delete pod $victim

# etcd 安全滚动重启：一次一个，等 Ready 再下一个（绝不要一次删多个，否则可能丢 quorum）
$ep='http://etcd-0.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-1.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-2.etcd-headless.apisix.svc.cluster.local:2379'
foreach ($p in 'etcd-0','etcd-1','etcd-2') {
    kubectl -n apisix delete pod $p
    kubectl -n apisix wait --for=condition=Ready "pod/$p" --timeout=180s
    kubectl -n apisix exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$ep endpoint health
}

# Ingress Controller 重启（双副本 leader election，重启期间数据面不受影响）
kubectl -n apisix rollout restart deployment/apisix-ingress-controller
```

> 改路由/上游/插件**不需要重启任何组件**：写入 etcd 后 APISIX 热加载（秒级），这也是不要再手工改 Pod 里配置的原因。

### 停止/恢复的注意点（已实测）

1. `scale 0` 不删 PVC：`data-etcd-0/1/2` 还在，重新 `scale 3` 就从磁盘恢复（member 已在 data-dir 里，不会重新 bootstrap；实测路由对象全部保留）。
2. 想真正清空数据：`kubectl -n apisix delete pvc data-etcd-0 data-etcd-1 data-etcd-2`，再启动 etcd 会重新建库（路由/上游全丢）。
3. **etcd 刚拉起时 `endpoint health` 可能报某个成员 `no such host` / `unhealthy`**：headless Service 的 DNS 和 endpoint 还在传播，等 10~20s 重跑即可，不是真故障。
4. **必须等 `rollout status` 全绿再跑 verify**：否则 Prometheus/Grafana 还没起来会报 `connection refused`，看起来像坏了一大片。实测的完整恢复到全绿约 1 分钟。
5. 恢复后 Dashboard「系统信息」会短暂显示 **6 个节点**：旧 Pod 的 `server-info` 报告在 `report_ttl=60s` 内还没过期，1 分钟后自动回到 3。
6. **Prometheus / Grafana 用 emptyDir**：停栈会丢历史指标（本次实测重启后序列清零）；大盘和数据源来自 ConfigMap，不会丢。要保留历史得换成 PVC。
7. 常驻 `port-forward.ps1` 大多会自动重连，但**个别 worker 可能直接退出**（本次实测 9180 没回来）——恢复后如果某个端口返回 000，重跑：
   `powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Stop` 再 `-Detach`。
8. etcd 停着期间 APISIX 日志会刷 `etcd unreachable`，恢复后自动重连，**不需要**重启 APISIX。
9. `demo-app`（演示后端）不在 APISIX 栈内：停栈时它仍在跑；要停也 `kubectl -n apisix scale deployment/demo-app --replicas=0`。
10. 卸载 ≠ 停止：`kubectl delete namespace apisix` 会连 PVC / ConfigMap 一起删（CRD 是集群级的，要单独删）。

### 常用检查与维护

```powershell
# 扩缩数据面
kubectl -n apisix scale deployment/apisix --replicas=4

# etcd 健康 / 成员（$ep 没定义就先执行这一行）
$ep='http://etcd-0.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-1.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-2.etcd-headless.apisix.svc.cluster.local:2379'
kubectl -n apisix exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$ep endpoint health
kubectl -n apisix exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$ep member list

# 备份配置（路由/上游/SSL 全在 etcd）
kubectl -n apisix exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$ep snapshot save /opt/bitnami/etcd/data/snap.db
kubectl -n apisix cp apisix/etcd-0:/opt/bitnami/etcd/data/snap.db .\etcd-snapshot.db

# 日志
kubectl -n apisix logs deploy/apisix -f
kubectl -n apisix logs deploy/apisix-ingress-controller -c manager -f
kubectl -n apisix logs deploy/prometheus --tail 30       # 看采集是否正常（宿主机 9090 → Status → Targets）

# 换 Grafana 地址（Dashboard 设置 页直接改，或写接口）
#   POST/PUT http://localhost:9000/apisix/admin/system_config
#   {"config_name":"grafana","payload":{"grafanaURL":"http://localhost:3000"}}

# 重新导入大盘（改完 grafana/ 下的 JSON 后）
kubectl -n apisix create configmap grafana-dashboard-apisix `
    --from-file=apisix-grafana-dashboard.json=.\grafana\apisix-grafana-dashboard.json `
    --dry-run=client -o yaml | kubectl apply -f -
kubectl -n apisix rollout restart deployment/grafana

# 卸载（PVC 在命名空间内，一起清掉）
kubectl delete namespace apisix

# 可选：清 apisix.apache.org 的 12 个 CRD（这些 CRD 没打标签，只能按名字筛）
# Gateway API 的 CRD 建议保留，其它组件也可能在用
kubectl get crd -o name | Select-String 'apisix\.apache\.org' | ForEach-Object { kubectl delete $_.Line }
```

### 重建 kind 集群后要做什么

`local-path` 的 PV 数据就在 kind 节点容器里，Docker Desktop 重建/重置集群会全部清空
（现象：etcd 重新建库、路由全丢、Dashboard 里空白）。重建后：

```powershell
powershell -ExecutionPolicy Bypass -File .\load-images.ps1
powershell -ExecutionPolicy Bypass -File .\deploy.ps1
```

### 想真正每节点 1 副本

```powershell
kubectl taint nodes desktop-control-plane node-role.kubernetes.io/control-plane:NoSchedule-
kubectl -n apisix rollout restart deployment/apisix
kubectl -n apisix delete pod -l app=etcd   # 让 etcd 重新分布
```

注意：去掉污点后 control-plane 会跑业务 Pod，本地可以这么玩，别在生产上照做。

## 踩坑记录（都已在清单/脚本中规避）

1. **`ssl.listen[].enable_http2` 已废弃**：3.9 起写到 `ssl.listen` 里会直接
   `ERROR: port level enable_http2 in ssl.listen is deprecated`，必须改用 `apisix.enable_http2`。
2. **APISIX 官方镜像里没有 curl/wget**：`kubectl exec ... curl` 一定失败，
   `verify.ps1` 改成在集群里起一个 alpine 客户端 Pod（busybox wget）做真实链路测试。
3. **404 响应不带 `Server` 头**：想校验版本必须命中有路由的 Host，否则只能看到 `HTTP/1.1 404`。
4. **`crictl images -q <全名>` 会误判**：对不存在的镜像也返回非空，导致「已存在，跳过」，
   镜像其实没进节点。改用 `crictl inspecti <ref>` 的退出码判断。
5. **kind 节点 `/tmp` 是 tmpfs（noexec）**：`docker cp` 必须走 `/root`，否则 `ctr import` 读不到。
6. **Docker Hub 直连超时**：统一经 `docker.xuanyuan.run` 拉取后 retag；`ghcr.io` 直连会卡在
   拉取阶段，改用南京大学镜像 `ghcr.nju.edu.cn`。
7. **Ingress Controller 2.2.0 带 ADC 边车**：manager 通过 `unix:/sockets/adc.sock` 调
   `ghcr.io/api7/adc:0.27.1` 生成声明式配置，两个容器都要 Ready 才是 2/2。
8. **IC 2.x 依赖 Gateway API 1.6 CRD**：不装会启动失败，`install-crds.ps1` 固定版本拉取
   （缓存到 `%TEMP%\apisix-crds`）。本地不起 admission webhook（没有 cert-manager）。
9. **IC 默认 `init_sync_delay: 20m`**：官方 chart 为了让集群稳定，首次同步要等 20 分钟，
   本地不改就是「路由迟迟不生效」。
10. **删 Pod 有极少数 502/连接拒绝**：endpoint 摘除与进程退出有竞态，加
    `preStop: sleep 10` 后本机实测 30/30 零失败。
11. **PowerShell 5.1 两个坑**：脚本含中文必须存成 UTF-8 **BOM**；原生命令的 stderr 在
    `$ErrorActionPreference='Stop'` 下会被当成终止错误，判断镜像存在要用 `cmd /c ... 2>nul`。
12. **密钥仅写入 Secret**。APISIX 和 Ingress Controller 共用 `apisix-admin`。轮换后滚动重启相关 Deployment。
13. **写了 `plugins` 就整体覆盖默认插件列表**：APISIX 的 `plugins` 不是追加而是替换，
    只写 `plugins: [server-info]` 会把 key-auth、prometheus 等全部关掉。本仓库把 3.21
    默认列表（镜像内 `apisix/cli/config.lua`）原样抄下来，仅在 `gzip` 后插了一行 `server-info`；
    升级 APISIX 版本时要重新对齐这份列表。
14. **Dashboard「系统信息」显示「暂无数据」**：这是 `server-info` 插件未启用的表现。
    启用后插件会周期性往 etcd 写 `/apisix/data_plane/server_info/<id>`（`report_ttl` 控制过期），
    Dashboard 读的就是这份报告。注意该插件自 3.x 起已标记 deprecated，未来版本会移除；
    另外它的 Control API（`/v1/server_info`）默认只监听 `127.0.0.1:9090`，宿主机看不到。
15. **Grafana 大盘导入后报 `Datasource ${DS_PROMETHEUS} was not found`**：官方 JSON 用输入变量
    `${DS_PROMETHEUS}` 选数据源，而文件 provisioning 不会做输入变量替换。解法：数据源 uid 固定为
    `prometheus`，并把 JSON 里的 `${DS_PROMETHEUS}` 全部替换成 `prometheus`（本仓库已替换）。
16. **Dashboard 内嵌 Grafana 白屏/拒绝连接**：两个原因——(1) Grafana 默认 `allow_embedding=false`，
    会被 `X-Frame-Options` 拦住，需 `GF_SECURITY_ALLOW_EMBEDDING=true`；(2) 未登录 Grafana 时 iframe
    只能看到登录页，需开匿名 `Viewer`（`GF_AUTH_ANONYMOUS_ENABLED=true`）。
17. **Grafana 地址写入 400 `payload is required`**：Dashboard 3.0.1 的接口是
    `POST/PUT /apisix/admin/system_config`，body 必须是
    `{"config_name":"grafana","payload":{"grafanaURL":"http://localhost:3000"}}`；
    `payload` 必须是**对象**（写成字符串会报 `cannot unmarshal string`），字段名是 snake_case。
18. **服务端写了 Grafana 地址，但「仪表板」页还是「您还未配置 Grafana」**：Dashboard 3.0.1 的前端
    源码里这一页是 `localStorage.getItem("GLOBAL_SETTING_GRAFANA_URL")`，**根本不读服务端**（
    日志里也看不到任何 `/apisix/admin/system_config` 请求）。必须在浏览器里存一次：
    ① 点「现在配置」进入 `/settings` 页填地址保存；或
    ② F12 控制台执行
    `localStorage.setItem('GLOBAL_SETTING_GRAFANA_URL','http://localhost:3000/d/bLlNuRLWz/apache-apisix?orgId=1&kiosk'); location.reload()`
    带 `kiosk` 参数可以去掉 Grafana 自己的顶部栏，内嵌更干净。
19. **仪表板页显示「该内容被屏蔽了」**：不是 Grafana 的锅。APISIX Dashboard 自己下发的响应头是
    `Content-Security-Policy: default-src 'self'; ...`（**没有 `frame-src`**，回落到 `default-src`），
    浏览器于是把 `localhost:3000` 的 iframe 当成非法来源拦掉。解法：在
    `04-dashboard.yaml` 的 `conf.security.content_security_policy` 里追加
    `frame-src http://localhost:3000`（同时把默认的 `x_frame_options: deny` 改成 `SAMEORIGIN`）。
20. **用 PS 5.1 改大盘 JSON 会把它弄成乱码**：`Get-Content`/`Set-Content` 默认按 ANSI 读写且会加 BOM，
    JSON 里只要有一个非 ASCII 字符就会写坏，Grafana 报 `invalid character '茂' looking for beginning of value`。
    处理大盘 JSON 统一用 [`grafana/build-dashboard.ps1`](grafana/build-dashboard.ps1)（.NET UTF-8 读写 + 写入前校验）。
21. **Grafana 大盘变量（service/route/instance…）全空、面板 No data**：不是 Grafana 的问题。APISIX 3.x 的
    `apisix_http_status` / `apisix_bandwidth` / `apisix_http_latency` 是 **per-route 指标**，只有
    「路由或服务上启用了 `prometheus` 插件」才会采集；只在 `plugins:` 列表里启用、或写成 `global_rule`
    都**不会**产生这些指标（本机两种都试过，均无数据）。正确做法：在 ApisixRoute 的 `http[].plugins`
    里加 `{name: prometheus, enable: true}`。
22. **给 Ingress 挂 `ApisixPluginConfig` 会把网关弄成 401**：用注解
    `k8s.apisix.apache.org/plugin-config-name` 引用 ApisixPluginConfig 后，IC 2.2.0 的 ADC 同步会把插件名
    当 `global_rule` 的 id 去增删，结果 etcd 里出现一条带 `hmac-auth` 的全局规则，所有请求返回
    `401 WWW-Authenticate: hmac`，同时 IC 日志刷 `DELETE /apisix/admin/global_rules/hmac-auth ... 404`。
    删掉该 CR 与该全局规则即恢复（本仓库的演示只用 ApisixRoute 内联方式）。
