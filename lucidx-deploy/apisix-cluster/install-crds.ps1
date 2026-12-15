<#
安装 Ingress Controller 2.2.0 依赖的 CRD：
  1) Gateway API 1.6.0 标准通道 CRD（IC 2.x 的 Gateway/GatewayClass/HTTPRoute 支持）
  2) apisix.apache.org 的 12 个 CRD（ApisixRoute / GatewayProxy / ApisixUpstream ...）

为什么不写进 05-ingress-controller.yaml：CRD 加起来上千行，且版本需要跟 IC 对齐，
放进仓库只会让清单难读。这里固定版本号在线拉取（结果缓存到 %TEMP%\apisix-crds），重复执行走缓存。

用法：powershell -ExecutionPolicy Bypass -File .\install-crds.ps1 [-Force]
#>
[CmdletBinding()]
param([switch]$Force)
$ErrorActionPreference = 'Stop'

$gatewayApiVersion = 'v1.6.0'
$icVersion = 'v2.2.0'
$cache = Join-Path $env:TEMP 'apisix-crds'
New-Item -ItemType Directory -Force -Path $cache | Out-Null

$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Get-RemoteFile {
    param([string]$Url, [string]$Name)
    $out = Join-Path $cache $Name
    if ((Test-Path $out) -and -not $Force) {
        Write-Host "==> 使用缓存 $Name"
        return $out
    }
    for ($i = 1; $i -le 3; $i++) {
        try {
            Write-Host "==> 下载 $Url"
            Invoke-WebRequest -Uri $Url -OutFile $out -UseBasicParsing -TimeoutSec 60
            return $out
        } catch {
            if ($i -eq 3) { throw "下载失败: $Url -> $($_.Exception.Message)" }
            Write-Host "    第 $i 次失败，重试..."
            Start-Sleep -Seconds 2
        }
    }
}

# 1) Gateway API 标准 CRD
$gatewayApiFile = Get-RemoteFile `
    -Url "https://github.com/kubernetes-sigs/gateway-api/releases/download/$gatewayApiVersion/standard-install.yaml" `
    -Name "gateway-api-$gatewayApiVersion-standard-install.yaml"
Write-Host '==> kubectl apply Gateway API CRDs'
kubectl apply -f $gatewayApiFile | Out-Null

# 2) apisix.apache.org CRD（12 个）
$icCrds = @(
    'apisix.apache.org_apisixconsumers.yaml',
    'apisix.apache.org_apisixglobalrules.yaml',
    'apisix.apache.org_apisixpluginconfigs.yaml',
    'apisix.apache.org_apisixroutes.yaml',
    'apisix.apache.org_apisixtlses.yaml',
    'apisix.apache.org_apisixupstreams.yaml',
    'apisix.apache.org_backendtrafficpolicies.yaml',
    'apisix.apache.org_consumers.yaml',
    'apisix.apache.org_gatewayproxies.yaml',
    'apisix.apache.org_httproutepolicies.yaml',
    'apisix.apache.org_l4routepolicies.yaml',
    'apisix.apache.org_pluginconfigs.yaml'
)

foreach ($crd in $icCrds) {
    $file = Get-RemoteFile `
        -Url "https://raw.githubusercontent.com/apache/apisix-ingress-controller/$icVersion/config/crd/bases/$crd" `
        -Name "ic-$icVersion-$crd"
    kubectl apply -f $file | Out-Null
}

Write-Host ''
Write-Host '==> 已安装的 CRD'
kubectl get crd | Select-String -Pattern 'apisix.apache.org|gateway.networking.k8s.io' | ForEach-Object { Write-Host "    $_" }
