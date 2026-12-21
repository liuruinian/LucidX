# 部署后自检 + 高可用演练
#
# 为什么在集群里起一个 alpine 客户端 Pod：APISIX 官方镜像里没有 curl/wget，
# 用 kubectl exec 做 HTTP 探活行不通；而且在 Pod 里访问 Service DNS 才是真实的客户端路径
# （能验证 Service -> 3 副本的负载均衡，而不是绕过 Service 直连某个 Pod）。
#
# 用法:
#   powershell -ExecutionPolicy Bypass -File .\verify.ps1            # 只做检查
#   powershell -ExecutionPolicy Bypass -File .\verify.ps1 -Drill     # 额外做「杀 Pod 不断流」演练
[CmdletBinding()]
param(
    [switch]$Drill
)
$ErrorActionPreference = 'Continue'
$ns = 'apisix'
$gw = 'http://apisix-gateway.apisix.svc.cluster.local:9080'
$client = 'apisix-check-client'
$clientImage = 'alpine:3.20.3'

function Ensure-Client {
    # 同名 Pod 可能还在 Terminating，先等它彻底消失再建，否则 kubectl run 会默默失败，
    # 后面的 wait 会匹配到正在消失的旧 Pod，exec 直接报 not found。
    kubectl -n $ns delete pod $client --ignore-not-found --wait=false 2>$null | Out-Null
    kubectl -n $ns wait --for=delete "pod/$client" --timeout=60s 2>$null | Out-Null
    # Use a Secret reference so the key never appears in kubectl arguments or the exec audit log.
    @{
        apiVersion = 'v1'
        kind = 'Pod'
        metadata = @{ name = $client; namespace = $ns }
        spec = @{
            automountServiceAccountToken = $false
            restartPolicy = 'Never'
            activeDeadlineSeconds = 3600
            containers = @(@{
                name = 'check'
                image = $clientImage
                command = @('sleep', '3600')
                env = @(@{
                    name = 'APISIX_ADMIN_KEY'
                    valueFrom = @{ secretKeyRef = @{ name = 'apisix-admin'; key = 'admin-key' } }
                })
            })
        }
    } | ConvertTo-Json -Depth 12 -Compress | kubectl create -f - | Out-Null
    if ($LASTEXITCODE -ne 0) { throw '检查 Pod 创建失败' }
    kubectl -n $ns wait --for=condition=Ready "pod/$client" --timeout=120s | Out-Null
}

# 在客户端 Pod 内用 busybox wget 取页面，$Header 形如 @('Host: demo.local')
function Fetch {
    param([string]$Url, [string[]]$Header = @(), [switch]$ShowHeaders)
    $cargs = @('-n', $ns, 'exec', $client, '--', 'wget', '-O', '-', '-T', '3')
    # busybox wget 的 -q 会把 -S 的响应头也抑制掉，要看头就不能加 -q
    if (-not $ShowHeaders) { $cargs += '-q' }
    if ($ShowHeaders) { $cargs += '-S' }
    foreach ($h in $Header) { $cargs += @('--header', $h) }
    $cargs += $Url
    (& kubectl @cargs 2>&1) -join "`n"
}

Write-Host '=== 1. 工作负载 / 存储'
kubectl -n $ns get deploy,statefulset,pod -o wide
kubectl -n $ns get pvc

Write-Host ''
Write-Host '=== 2. etcd 集群健康（3 个 endpoint 全绿才算高可用）'
$endpoints = 'http://etcd-0.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-1.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-2.etcd-headless.apisix.svc.cluster.local:2379'
kubectl -n $ns exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$endpoints endpoint health
Write-Host '    etcd 成员：'
kubectl -n $ns exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$endpoints member list

Write-Host ''
Write-Host '=== 3. 三个 APISIX 实例逐个直连（Pod IP，绕开 Service）'
Ensure-Client
# 用 -o json 而不是 jsonpath：避免 PowerShell 里反引号/引号与 Go template 互相嵌入
$podList = (kubectl -n $ns get pod -l app=apisix -o json | ConvertFrom-Json).items
$rows = $podList | Where-Object { $_.status.podIP } | ForEach-Object { "$($_.status.podIP)|$($_.metadata.name)" }
foreach ($row in $rows) {
    $ip, $name = $row.Split('|')
    $admin = kubectl -n $ns exec $client -- sh -c 'wget -qO- -T 3 --header "X-API-KEY: $APISIX_ADMIN_KEY" "http://$1:9180/apisix/admin/routes"' -- $ip
    if ($admin -match '"total"') { $state = 'admin=OK' } else { $state = 'admin=FAIL' }
    # 注意：不带 Host 的请求会命中 404，而 404 响应不带 Server 头，所以这里直接请求演示路由
    $hdr = Fetch -Url "http://${ip}:9080/" -Header @('Host: demo.local') -ShowHeaders
    $ver = 'version=?'
    if ($hdr -match 'APISIX/(\d+\.\d+\.\d+)') { $ver = "APISIX/$($Matches[1])" }
    Write-Host ("  {0,-42} {1,-12} {2}" -f $name, $ip, "$state  $ver")
}

Write-Host ''
Write-Host '=== 4. 声明式路由（Ingress Controller 同步结果）'
kubectl -n $ns get ingressclass,gatewayproxy,apisixroute,ingress
$cnt = (kubectl -n $ns exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$endpoints get / --prefix --keys-only 2>$null | Select-String -Pattern '/routes/').Count
Write-Host "    etcd 里的路由对象数：$cnt"
$nodes = (kubectl -n $ns exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$endpoints get / --prefix --keys-only 2>$null | Select-String -Pattern '/data_plane/server_info/').Count
Write-Host "    server-info 上报的节点数：$nodes（Dashboard「系统信息」页读的就是这份数据，应为 3）"

Write-Host ''
Write-Host '=== 5. 通过网关 Service 访问演示后端'
$r1 = Fetch -Url "$gw/" -Header @('Host: demo.local')
$r2 = Fetch -Url "$gw/" -Header @('Host: route.local')
Write-Host "  Ingress      (Host: demo.local)  -> $r1"
Write-Host "  ApisixRoute  (Host: route.local) -> $r2"
if ($r1 -match 'hello from apisix') { Write-Host '  Ingress 链路 OK' }
else { Write-Host '  !! Ingress 链路未生效：kubectl -n apisix logs deploy/apisix-ingress-controller' }
if ($r2 -match 'hello from apisix') { Write-Host '  ApisixRoute 链路 OK' }
else { Write-Host '  !! ApisixRoute 链路未生效' }

Write-Host ''
Write-Host '=== 6. 可观测性（Prometheus 抓 3 个实例 + Grafana）'
$targets = Fetch -Url 'http://prometheus.apisix.svc.cluster.local:9090/api/v1/targets'
$up = ([regex]::Matches($targets, '"health":"up"')).Count
$down = ([regex]::Matches($targets, '"health":"down"')).Count
$apisixTargets = ([regex]::Matches($targets, '"scrapePool":"apisix"')).Count
Write-Host "  Prometheus targets: up=$up down=$down，其中 apisix job=$apisixTargets（期望 3）"
if ($apisixTargets -lt 3) { Write-Host '  !! 没抓到 3 个 APISIX 实例，检查 apisix-metrics-headless 与 9091 端口' }
$gh = Fetch -Url 'http://grafana.apisix.svc.cluster.local:3000/api/health'
Write-Host "  Grafana health: $gh"
# 仪表板页要 iframe 嵌入 Grafana，Dashboard 自己的 CSP 必须放行 frame-src
$dh = Fetch -Url 'http://apisix-dashboard.apisix.svc.cluster.local:9000/dashboard' -ShowHeaders
if ($dh -match 'frame-src') { Write-Host '  Dashboard CSP 已放行 Grafana iframe' }
else { Write-Host '  !! Dashboard CSP 没有 frame-src，仪表板页的 iframe 会被浏览器拦截（见 README 踩坑 19）' }
# per-route 指标：prometheus 插件必须挂在路由上（global_rule 上不生效）
$st = Fetch -Url 'http://prometheus.apisix.svc.cluster.local:9090/api/v1/query?query=count(apisix_http_status)'
$m = [regex]::Match($st, '"value":\[[^,]+,"(\d+)"\]')
if ($m.Success -and [int]$m.Groups[1].Value -ge 1) { Write-Host "  per-route 指标已采集（apisix_http_status 序列数=$($m.Groups[1].Value)）" }
else { Write-Host '  !! 没有 apisix_http_status：确认路由上挂了 prometheus 插件（见 README 踩坑 21）' }

if ($Drill) {
    Write-Host ''
    Write-Host '=== 7. 高可用演练：删除 1 个 APISIX Pod，客户端持续通过 Service 请求'
    $victim = ($rows[-1].Split('|'))[1]
    Write-Host "  被杀 Pod = $victim"
    $ok = 0; $fail = 0; $deleted = $false
    for ($i = 1; $i -le 30; $i++) {
        if ($i -eq 5 -and -not $deleted) {
            kubectl -n $ns delete pod $victim --wait=false | Out-Null
            $deleted = $true
            Write-Host "  [t+$i] 已删除 $victim"
        }
        $out = Fetch -Url "$gw/" -Header @('Host: demo.local')
        if ($out -match 'hello from apisix') { $ok++ } else { $fail++ }
        Start-Sleep -Milliseconds 400
    }
    Write-Host "  结果：成功 $ok 次，失败 $fail 次"
    if ($fail -eq 0) { Write-Host '  高可用验证通过：单 Pod 故障期间零失败（PDB + 其余 2 副本承接）' }
    else { Write-Host '  存在失败请求，检查 kubectl -n apisix get endpointslice -l kubernetes.io/service-name=apisix-gateway' }

    Write-Host ''
    Write-Host '  等待 Deployment 恢复到 3 副本...'
    kubectl -n $ns rollout status deployment/apisix --timeout=180s
}

Write-Host ''
Write-Host '=== 8. 清理临时客户端 Pod'
kubectl -n $ns delete pod $client --ignore-not-found --wait=false | Out-Null

Write-Host ''
Write-Host '=== 9. 宿主机访问方式'
Write-Host '  powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Detach'
Write-Host '  网关:      curl.exe -H "Host: demo.local" http://localhost:9080/'
Write-Host '  Admin API: curl.exe -H "X-API-KEY: <key>" http://localhost:9180/apisix/admin/routes'
Write-Host '  Dashboard: http://localhost:9000  (APISIX_DASHBOARD_PASSWORD)'
Write-Host '  Grafana:   http://localhost:3000  (内置 APISIX 大盘)'
Write-Host '  Prometheus:http://localhost:9090'
