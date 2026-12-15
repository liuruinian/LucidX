# 把 APISIX 相关镜像导入 kind 集群的全部节点（Docker Desktop kind 无 kind CLI 时的等价做法）
# 宿主机 Docker Hub 直连超时，统一经 docker.xuanyuan.run 镜像站拉取后 retag 成官方名字。
# 用法: powershell -ExecutionPolicy Bypass -File .\load-images.ps1 [-Force]
[CmdletBinding()]
param(
    # 忽略 %TEMP%\kind-images 里已导出的 tar，重新 docker save
    [switch]$Force
)
$ErrorActionPreference = 'Stop'

$nodes = @('desktop-control-plane', 'desktop-worker', 'desktop-worker2')

# 本地镜像名 = 清单里用的官方名；值是拉取地址
# Docker Hub 走镜像站（直连超时）；ghcr.io 宿主机可直连，不走镜像站
$images = [ordered]@{
    'apache/apisix:3.21.0-debian'                  = 'docker.xuanyuan.run/apache/apisix:3.21.0-debian'
    'bitnamilegacy/etcd:3.5.21'                    = 'docker.xuanyuan.run/bitnamilegacy/etcd:3.5.21'
    'apache/apisix-dashboard:3.0.1-alpine'         = 'docker.xuanyuan.run/apache/apisix-dashboard:3.0.1-alpine'
    'apache/apisix-ingress-controller:2.2.0'       = 'docker.xuanyuan.run/apache/apisix-ingress-controller:2.2.0'
    # ghcr.io 直连极慢（经常卡在拉取），改用南京大学 GHCR 镜像站，拉下来再 retag 回 ghcr.io 名字
    'ghcr.io/api7/adc:0.27.1'                      = 'ghcr.nju.edu.cn/api7/adc:0.27.1'
    'hashicorp/http-echo:1.0'                      = 'docker.xuanyuan.run/hashicorp/http-echo:1.0'
    # 自检用的集群内 HTTP 客户端（alpine 自带 busybox wget）；APISIX 镜像里没有 curl
    'alpine:3.20.3'                                = 'docker.xuanyuan.run/alpine:3.20.3'
    # 可观测性
    'prom/prometheus:v3.5.0'                       = 'docker.xuanyuan.run/prom/prometheus:v3.5.0'
    'grafana/grafana:12.1.0'                       = 'docker.xuanyuan.run/grafana/grafana:12.1.0'
}

$tmp = Join-Path $env:TEMP 'kind-images'
New-Item -ItemType Directory -Force -Path $tmp | Out-Null

function Test-LocalImage([string]$name) {
    $found = docker images --format '{{.Repository}}:{{.Tag}}' | Where-Object { $_ -eq $name }
    return [bool]$found
}

foreach ($local in $images.Keys) {
    $remote = $images[$local]

    if (-not (Test-LocalImage $local)) {
        Write-Host "==> docker pull $remote"
        docker pull $remote
        if ($LASTEXITCODE -ne 0) { throw "pull failed: $remote" }
        docker tag $remote $local
        if ($LASTEXITCODE -ne 0) { throw "tag failed: $remote -> $local" }
    } else {
        Write-Host "==> 已存在本地镜像 $local，跳过拉取"
    }

    $tar = Join-Path $tmp (($local -replace '[:/@]', '_') + '.tar')
    if ($Force -or -not (Test-Path $tar)) {
        Write-Host "==> docker save $local -> $tar"
        docker save -o $tar $local
        if ($LASTEXITCODE -ne 0) { throw "save failed: $local" }
    }

    foreach ($n in $nodes) {
        # 节点里已经有这个镜像就不重复导入（导入 1GB+ 的 tar 很慢）
        # 注意：不能用 `crictl images -q <全名>` 判断，它对不存在的镜像也返回非空；
        # 这里用 cmd /c 2>nul 包一层，避免 PS 5.1 把原生 stderr 当成终止错误
        # ghcr.io 的镜像在 containerd 里不带 docker.io 前缀，不能一律拼 docker.io/
        $ref = if ($local -match '^(ghcr|quay)\.io/') { $local } else { "docker.io/$local" }
        cmd /c "docker exec $n crictl inspecti $ref 2>nul" | Out-Null
        if ($LASTEXITCODE -eq 0) {
            Write-Host "==> $n 已存在 $local，跳过"
            continue
        }
        Write-Host "==> import $local -> $n"
        # 注意：kind 节点的 /tmp 是 tmpfs（noexec），docker cp 必须走 /root
        docker cp $tar "${n}:/root/img.tar"
        docker exec $n ctr -n k8s.io images import /root/img.tar | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "import failed: $local -> $n" }
        docker exec $n sh -c 'rm -f /root/img.tar'
    }
}

Write-Host ''
Write-Host '==> 校验各节点镜像'
foreach ($n in $nodes) {
    Write-Host "--- $n"
    docker exec $n crictl images 2>$null |
        Select-String -Pattern 'apisix|etcd|http-echo' |
        ForEach-Object { Write-Host "    $_" }
}
Write-Host 'done'
