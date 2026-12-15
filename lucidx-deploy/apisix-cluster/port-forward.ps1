<#
常驻端口转发：后台独立进程运行，不受当前终端 Ctrl+C / 关窗口影响，断线自动重连。

用法：
  # 后台启动（网关 9080/9443 + Admin 9180 + Dashboard 9000）
  powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Detach

  # 查看/停止
  powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Stop

  # 前台运行单个（想看日志时用；此时 Ctrl+C 仍会停）
  powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Worker -Service apisix-gateway -Map 9080:9080

日志目录：%TEMP%\apisix-port-forward\*.log
#>
[CmdletBinding()]
param(
    [string]$Namespace = 'apisix',
    [string]$Service = 'apisix-gateway',
    [string]$Map = '9080:9080',
    [switch]$Detach,
    [switch]$Worker,
    [switch]$Stop
)

$ErrorActionPreference = 'Continue'
$runDir = Join-Path $env:TEMP 'apisix-port-forward'
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

function Get-WorkerProcess {
    Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -and $_.CommandLine -match 'port-forward\.ps1' -and $_.CommandLine -match '-Worker' -and $_.CommandLine -match 'apisix' }
}

# ---------- 停止 ----------
if ($Stop) {
    Get-CimInstance Win32_Process -Filter "Name='kubectl.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -and $_.CommandLine -match 'port-forward' -and $_.CommandLine -match 'apisix' } |
        ForEach-Object { Write-Host "停止 kubectl (pid=$($_.ProcessId))"; Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Get-WorkerProcess | ForEach-Object { Write-Host "停止 worker (pid=$($_.ProcessId))"; Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Write-Host '已全部停止'
    return
}

# ---------- 后台模式：为每个目标起一个隐藏的 worker 进程 ----------
if ($Detach) {
    $targets = @(
        @{ Svc = 'apisix-gateway'; Map = '9080:9080' },
        @{ Svc = 'apisix-gateway'; Map = '9443:9443' },
        @{ Svc = 'apisix-admin'; Map = '9180:9180' },
        @{ Svc = 'apisix-dashboard'; Map = '9000:9000' },
        @{ Svc = 'grafana'; Map = '3000:3000' },
        @{ Svc = 'prometheus'; Map = '9090:9090' }
    )
    foreach ($t in $targets) {
        $argList = @(
            '-NoProfile', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass',
            '-File', $PSCommandPath,
            '-Worker', '-Service', $t.Svc, '-Map', $t.Map, '-Namespace', $Namespace
        )
        Start-Process powershell -WindowStyle Hidden -ArgumentList $argList | Out-Null
        Write-Host "已在后台启动: svc/$($t.Svc)  $($t.Map)"
    }
    Write-Host "日志目录: $runDir"
    Write-Host ''
    Write-Host '访问：'
    Write-Host '  网关      http://localhost:9080   (请求带 Host: demo.local / route.local)'
    Write-Host '  网关 TLS  https://localhost:9443'
    Write-Host '  Admin API http://localhost:9180/apisix/admin/routes'
    Write-Host '  Dashboard http://localhost:9000  (admin / admin)'
    Write-Host '  Grafana   http://localhost:3000  (admin / admin，匿名只读也可)'
    Write-Host '  Prometheus http://localhost:9090'
    Write-Host '停止: powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Stop'
    return
}

# ---------- worker：循环运行 kubectl port-forward，断开即重连 ----------
$logFile = Join-Path $runDir ("{0}-{1}.log" -f $Service, ($Map -replace ':', '-'))
while ($true) {
    Add-Content -Path $logFile -Value ("[{0}] start kubectl -n {1} port-forward svc/{2} {3}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Namespace, $Service, $Map)
    kubectl -n $Namespace port-forward "svc/$Service" $Map 2>&1 | ForEach-Object {
        Add-Content -Path $logFile -Value "    $_"
    }
    Add-Content -Path $logFile -Value ("[{0}] disconnected, retry in 2s" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
    Start-Sleep -Seconds 2
}
