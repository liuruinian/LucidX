# 一键部署 APISIX 3.21 高可用集群
# 用法: powershell -ExecutionPolicy Bypass -File .\deploy.ps1 [-SkipCrds] [-NoDemo]
[CmdletBinding()]
param(
    # CRD 已装过可跳过（省一次网络下载）
    [switch]$SkipCrds,
    # 不部署演示后端与演示路由
    [switch]$NoDemo
)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot

$ns = 'apisix'

function Wait-Rollout([string]$kind, [string]$name, [int]$timeoutSec = 300) {
    kubectl -n $ns rollout status "$kind/$name" --timeout="${timeoutSec}s"
    if ($LASTEXITCODE -ne 0) { throw "$kind/$name 未在 ${timeoutSec}s 内就绪" }
}

try {
    Write-Host '==> [1/7] 前置检查'
    kubectl get nodes -o name | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'kubectl 无法连接集群' }

    # 镜像必须在 kind 节点里（Docker Desktop 的 kind 节点用独立 containerd，宿主机有镜像不等于节点有）
    $missing = @()
    foreach ($img in @('apache/apisix:3.21.0-debian', 'bitnamilegacy/etcd:3.5.21', 'apache/apisix-dashboard:3.0.1-alpine', 'apache/apisix-ingress-controller:2.2.0', 'prom/prometheus:v3.5.0', 'grafana/grafana:12.1.0')) {
        cmd /c "docker exec desktop-control-plane crictl inspecti docker.io/$img 2>nul" | Out-Null
        if ($LASTEXITCODE -ne 0) { $missing += $img }
    }
    if ($missing.Count -gt 0) {
        Write-Host "    节点缺少镜像: $($missing -join ', ')"
        throw '请先执行: powershell -ExecutionPolicy Bypass -File .\load-images.ps1'
    }
    Write-Host '    镜像检查通过'

    if (-not $SkipCrds) {
        Write-Host '==> [2/7] 安装 CRD（Gateway API 1.6 + apisix.apache.org）'
        & "$PSScriptRoot\install-crds.ps1"
        if ($LASTEXITCODE -ne 0) { throw 'install-crds.ps1 失败' }
    } else {
        Write-Host '==> [2/7] 跳过 CRD 安装'
    }

    Write-Host '==> [3/7] namespace / secret'
    kubectl apply -f .\00-namespace.yaml
    kubectl apply -f .\01-secret.yaml

    Write-Host '==> [4/7] etcd 三节点'
    kubectl apply -f .\02-etcd.yaml
    Wait-Rollout 'statefulset' 'etcd' 300

    $endpoints = 'http://etcd-0.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-1.etcd-headless.apisix.svc.cluster.local:2379,http://etcd-2.etcd-headless.apisix.svc.cluster.local:2379'
    Write-Host '    etcd 集群健康检查：'
    kubectl -n $ns exec etcd-0 -- /opt/bitnami/etcd/bin/etcdctl --endpoints=$endpoints endpoint health

    Write-Host '==> [5/7] APISIX 三副本'
    kubectl apply -f .\03-apisix.yaml
    Wait-Rollout 'deployment' 'apisix' 300

    # 01-secret.yaml 与 03-apisix.yaml 里的 admin key 是两处手写，必须一致
    $b64 = kubectl -n $ns get secret apisix-admin -o jsonpath='{.data.admin-key}'
    $keyInSecret = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64))
    $configYaml = kubectl -n $ns get configmap apisix-config -o jsonpath='{.data.config\.yaml}'
    $m = [regex]::Match($configYaml, 'key:\s*"([^"]+)"')
    if (-not $m.Success) { throw 'apisix-config 里找不到 admin_key' }
    if ($m.Groups[1].Value -ne $keyInSecret) {
        throw "admin key 不一致：01-secret.yaml=$keyInSecret  03-apisix.yaml=$($m.Groups[1].Value)"
    }
    Write-Host '    admin key 一致性检查通过'

    Write-Host '==> [6/7] Dashboard + Ingress Controller'
    kubectl apply -f .\04-dashboard.yaml
    kubectl apply -f .\05-ingress-controller.yaml
    Wait-Rollout 'deployment' 'apisix-dashboard' 180
    Wait-Rollout 'deployment' 'apisix-ingress-controller' 180

    if (-not $NoDemo) {
        Write-Host '==> [7/8] 演示后端与路由'
        kubectl apply -f .\07-demo.yaml
        Wait-Rollout 'deployment' 'demo-app' 180
    } else {
        Write-Host '==> [7/8] 跳过演示资源'
    }

    Write-Host '==> [8/8] Prometheus + Grafana'
    # 大盘 JSON 单独放在 grafana\ 目录（41KB，不塞进 YAML 里），用 create configmap 生成
    kubectl -n $ns create configmap grafana-dashboard-apisix `
        --from-file=apisix-grafana-dashboard.json=.\grafana\apisix-grafana-dashboard.json `
        --dry-run=client -o yaml | kubectl apply -f - | Out-Null
    kubectl apply -f .\08-observability.yaml
    Wait-Rollout 'deployment' 'prometheus' 180
    Wait-Rollout 'deployment' 'grafana' 180

    # 把 Grafana 地址写进 Dashboard 服务端的 system_config（供「设置」页回显/其它客户端使用）
    # 注意：Dashboard 3.0.1 的「仪表板」页实际读的是浏览器 localStorage 里的
    # GLOBAL_SETTING_GRAFANA_URL，服务端这条记录它不读，所以首次仍需在浏览器里保存一次。
    $grafanaUrl = 'http://localhost:3000/d/bLlNuRLWz/apache-apisix?orgId=1&kiosk'
    $pf = Start-Process kubectl -ArgumentList @('-n', $ns, 'port-forward', 'svc/apisix-dashboard', '19000:9000') -PassThru -WindowStyle Hidden
    try {
        Start-Sleep -Seconds 4
        $login = Invoke-RestMethod -Uri 'http://127.0.0.1:19000/apisix/admin/user/login' -Method Post `
            -ContentType 'application/json' -Body '{"username":"admin","password":"admin"}' -TimeoutSec 15
        $headers = @{ Authorization = $login.data.token }
        # payload 必须是对象；config_name 固定 grafana
        $body = '{"config_name":"grafana","payload":{"grafanaURL":"' + $grafanaUrl + '"}}'
        try {
            Invoke-RestMethod -Uri 'http://127.0.0.1:19000/apisix/admin/system_config' -Method Put `
                -Headers $headers -ContentType 'application/json' -Body $body -TimeoutSec 15 | Out-Null
        } catch {
            # 首次没有记录时 PUT 会失败，改用 POST 创建
            Invoke-RestMethod -Uri 'http://127.0.0.1:19000/apisix/admin/system_config' -Method Post `
                -Headers $headers -ContentType 'application/json' -Body $body -TimeoutSec 15 | Out-Null
        }
        Write-Host "    服务端已记录 Grafana 地址：$grafanaUrl"
    } catch {
        Write-Host "    警告：写入服务端 Grafana 地址失败（不影响使用）：$($_.Exception.Message)"
    } finally {
        Stop-Process -Id $pf.Id -Force -ErrorAction SilentlyContinue
    }
    Write-Host ''
    Write-Host '    仪表板页还需在浏览器里配一次（前端只读 localStorage）：'
    Write-Host '      方式一：Dashboard 左侧「现在配置」→ 地址填上面这个 URL → 保存'
    Write-Host "      方式二：F12 控制台执行  localStorage.setItem('GLOBAL_SETTING_GRAFANA_URL','$grafanaUrl'); location.reload()"

    Write-Host ''
    Write-Host '部署完成，当前资源：'
    kubectl -n $ns get pod,svc,pvc -o wide
    kubectl -n $ns get ingressclass,gatewayproxy,apisixroute

    Write-Host ''
    Write-Host '下一步：'
    Write-Host '  自检：      powershell -ExecutionPolicy Bypass -File .\verify.ps1'
    Write-Host '  端口转发：  powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Detach'
    Write-Host '  网关：      http://localhost:9080  (Host: demo.local)'
    Write-Host '  Dashboard： http://localhost:9000  (admin / admin)'
    Write-Host '  Grafana：   http://localhost:3000  (admin / admin，或匿名只读)'
    Write-Host '  Prometheus：http://localhost:9090'
    Write-Host '  Admin API： http://localhost:9180/apisix/admin/routes  (X-API-KEY)'
}
finally {
    Pop-Location
}
