<#
NodePort 宿主机可用化：在 kind 网络上跑一个常驻 TCP 代理容器，
把宿主机端口 (9080/9443/9180/9000) 发布并转发到节点上的 NodePort (31080/31443/31180/31900)。

Docker Desktop 的 kind 节点在 WSL2 内网（172.19.0.x），宿主机无法直连，
所以单纯建 NodePort Service 是不够的，必须经过这个代理容器。

前置：kubectl apply -f .\06-nodeport.yaml

用法：
  powershell -ExecutionPolicy Bypass -File .\nodeport-proxy.ps1 -Start
  powershell -ExecutionPolicy Bypass -File .\nodeport-proxy.ps1 -Stop
  powershell -ExecutionPolicy Bypass -File .\nodeport-proxy.ps1 -Start -NodeName desktop-worker   # 指定转发到哪个节点
#>
[CmdletBinding()]
param(
    [switch]$Start,
    [switch]$Stop,
    [string]$Name = 'apisix-nodeport-proxy',
    [string]$KindNetwork = 'kind',
    [string]$NodeName = 'desktop-control-plane',
    [string]$Image = 'docker.xuanyuan.run/node:20-alpine',
    [string]$Ports = '9080:31080,9443:31443,9180:31180,9000:31900'
)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot

function Remove-ProxyContainer {
    # 原生命令的 stderr 会触发 NativeCommandError，先判存在再删
    $exists = docker ps -a --filter "name=^$Name$" --format '{{.Names}}'
    if ($exists -contains $Name) { docker rm -f $Name | Out-Null }
}

if ($Stop) {
    Remove-ProxyContainer
    Write-Host "已删除代理容器 $Name"
    Pop-Location
    return
}

# 校验节点容器名（转发目标）
$nodeExists = docker ps --filter "name=$NodeName" --format '{{.Names}}'
if ($nodeExists -notcontains $NodeName) {
    throw "找不到 kind 节点容器 '$NodeName'，现有：$($nodeExists -join ', ')"
}

# 校验宿主机端口没被占用（port-forward.ps1 也占 9080/9180/9000，两者只能选一个）
foreach ($p in $Ports.Split(',')) {
    $local = [int]($p.Split(':')[0])
    $inUse = Get-NetTCPConnection -LocalPort $local -State Listen -ErrorAction SilentlyContinue
    if ($inUse) {
        Write-Host "!! 宿主机端口 $local 已被占用（多半是 port-forward.ps1 在跑）"
        Write-Host '   先执行: powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Stop'
        throw "端口 $local 被占用"
    }
}

# 每次重建，保证端口/镜像参数生效
Remove-ProxyContainer

$publishArgs = @()
foreach ($p in $Ports.Split(',')) { $publishArgs += @('-p', $p) }

docker create --name $Name --network $KindNetwork --restart unless-stopped `
    -e "TARGET=$NodeName" -e "PORTS=$Ports" `
    @publishArgs $Image node /nodeport-proxy.js | Out-Null

# node 镜像里没有 /app 目录，放根目录（docker cp 不会自动建父目录）
docker cp .\nodeport-proxy.js "${Name}:/nodeport-proxy.js"
docker start $Name | Out-Null
Start-Sleep -Seconds 2

Write-Host "代理容器 $Name 已启动（$KindNetwork 网络 -> $NodeName）"
Write-Host ("端口映射: {0}" -f ($Ports -replace ',', '  '))
Write-Host '宿主机访问:'
Write-Host '  http://localhost:9080/    网关 (请求带 Host: demo.local)'
Write-Host '  https://localhost:9443/   网关 TLS'
Write-Host '  http://localhost:9180/    Admin API'
Write-Host '  http://localhost:9000/    Dashboard (admin / admin)'
Write-Host ''
docker logs $Name 2>&1 | ForEach-Object { Write-Host "  $_" }
Pop-Location
