# Kubernetes 部署与演练

仅在已批准的命名空间操作。实测基线为三节点 kind、Kubernetes 1.35.8、Metrics Server 0.9.2、
Linux amd64 和支持 NetworkPolicy 的 CNI。生产使用站点的受控指标服务与证书。
先在独立环境演练，再审核资源、路由、证书、容量和变更窗口。

## 一次性本机演练

准备 Docker、kind 0.33.0、kubectl 1.35.8、Python、PyYAML 和 cryptography。
从可信源安装并校验工具。当前验证机使用 cryptography 50.0.1 生成临时 TLS 证书。
用[构建流程](../../README.md#部署开发和授权)准备两个不同修订的镜像，当前五个镜像和上一版 System 都需有本机标签。
先核对 Docker 为本机守护进程，报告路径必须尚不存在。

```sh
python -u lucidx-deploy/k8s/rehearse.py --tag "$NEW_TAG" --alternate-tag "$PREVIOUS_TAG" --report "$NEW_REPORT"
```

脚本创建独立的集群、kubeconfig 和两张带归属标签的网络，核对控制面与节点身份，
校验 Metrics Server 镜像与组件清单摘要，只批准签名、主题和备用名称与本次节点相符的服务证书请求。
若组件源不可访问，停止排查，禁止跳过 TLS 验证。应用在隔离网络使用临时依赖。
演练结束即回收本次资源。进程异常中断时先核对本次输出的集群名、网络标签、成员及 Compose 项目归属，
不要清理全局 Docker 资源或操作默认集群。

- 默认五个角色。用[代码生成器](../codegen/README.md)的独立服务模板生成并注册 `lucidx-stock` 后，
  以相同服务 Dockerfile 和依赖检查构建 `lucidx/lucidx-stock:$NEW_TAG`，才可加 `--stock`。
  示例使用单独数据库、用户与迁移，服务端口 8090。它不在五镜像标准交付包内。
- 检查服务端 dry-run、双副本跨节点、前端到 BFF 放行与到 System 拒绝、浏览器入口、持续业务读取、
  滚动升级、单 Pod 驱逐及第二次驱逐拒绝、灰度失败回退、HPA 扩到上限后恢复目标。
  触发扩容时临时降低隔离集群的 CPU 目标，禁止把该刺激参数带到生产。
- 看报告中的 `reads`、`rolling`、`eviction`、`canary` 及扩容数据。滚动期至少两个就绪副本，
  单 Pod 故障至少一个，持续读取无错误。故障演练采用受 PDB 约束的驱逐，不能证明节点或机房双故障可用。

## 站点预配置

1. 为 staging、canary、production 分别创建以 `-staging`、`-canary`、`-production` 结尾的独立命名空间，
   至少两台可调度工作节点。站点预置私仓只读凭据、DNS、受限安全策略、指标 API、外部依赖与备份。
   路由方提供对应的独立 HTTPS 入口，灰度入口只接入授权队列。首次安装由站点管理员审批。
2. 拷贝 [site.example.yaml](../../lucidx-deploy/k8s/site.example.yaml) 到受保护目录。
   按实际路由填写 PostgreSQL、Nacos、Redis、APISIX 和签发方地址及端口。
   每个出站目标精确到单主机，替换示例保留网段，DNS 变更前先审查策略。
   核对 CoreDNS 的 `k8s-app=kube-dns` 及指定边缘命名空间的 `app=apisix` 标签。
3. 从经验证的 `images.json` 读取五个键 `frontend`、`lucidx-auth`、`lucidx-system`、`lucidx-bff`、
   `lucidx-gateway`，值为仓库地址加 `@sha256:` 和 64 位摘要。选配示例再加 `lucidx-stock`。
   对照渲染结果的 `configMapKeyRef`、`secret.items` 建立不可变版本，
   `lucidx-site-<configRevision>` 仅含非敏感值，`<角色>-<secretRevision>` 只含该角色挂载的原始单值。
   仅给 Auth 的 `lucidx-signer-<secretRevision>` 使用键 `lucidx-auth.jwks`。
   Secret 由密钥管理器创建，不放进仓库、渲染结果、工单或 CI 制品。
4. 先确认 Redis 持久化和审计补偿。HPA 目标 CPU 70%，副本 2～3，单次增加一个，缩容稳定期 300 秒。
   每角色 PDB 为 `maxUnavailable=1`，滚动升级允许多一个副本且不可用上限为 0。
   Java 容器申请 350m CPU、512Mi 内存，上限 2 CPU、1Gi，预留终止时间 70 秒。
   配置变更与升级串行处理，等待终止中的旧副本完全退出。

**数据库预算**。用扣除保留槽后的普通连接数。按每角色 3 个常规副本、1 个滚动增量、1 个额外灰度副本和
3 个终止中的旧副本计算。默认 System 每副本 10 个，含示例时 System 7 个、Stock 3 个。
示例合计 `8 × (7 + 3) + 10 = 90`，普通额度 97。共享实例上的其他站点、完整灰度命名空间、
迁移、运维和后台作业都应另计入 `otherConnections`。不能把额外一个灰度槽当作完整第二套部署。
超预算时先降低实际并发占用或增加容量，重新渲染并验证数据库端限制。

## 首装与滚动升级

在受控目录设置下列本机路径和站点上下文。仅前两条用于预检。

```sh
python lucidx-deploy/k8s/render.py --site "$SITE" --images "$IMAGES" --output "$NEW_MANIFEST"
kubectl --kubeconfig "$SITE_KUBECONFIG" --context "$SITE_CONTEXT" apply --server-side --dry-run=server -f "$NEW_MANIFEST"
```

核对清单只有目标命名空间及 25 个资源，选配示例时 30 个。所有 Service 为 ClusterIP。
首装批准后从第二条去掉 `--dry-run=server`，检查 Deployment、HPA、PDB、就绪探针、内部 DNS 和入口拒绝行为。
只对授权入口开放前端 8088 和 Gateway 8080。不要暴露 Actuator、内部接口、数据库或 Java 宿主机端口。

后续只更换镜像时用[发布流程](../release/README.md)。执行身份只能读取目标命名空间的 Deployment、HPA、PDB，
并补丁更新批准的 Deployment。变更前后通过站点 HTTPS 入口用专用合成租户验证首页、匿名拒绝、CSRF、
会话 Cookie、只读角色列表、退出和失效。预先为该身份准备受限的非空角色列表。
失败时保留原始清单、前后摘要和脱敏的结果。按[回退手册](../ROLLBACK.md)确认业务已恢复。
