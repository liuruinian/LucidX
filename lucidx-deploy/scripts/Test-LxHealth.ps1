[CmdletBinding()]
param(
    [string] $BaseUrl = 'http://127.0.0.1',
    [int] $GatewayPort = $env:LUCIDX_GATEWAY_PORT,
    [int] $AuthPort = $env:LUCIDX_AUTH_PORT,
    [int] $SystemPort = $env:LUCIDX_SYSTEM_PORT,
    [int] $BffPort = $env:LUCIDX_BFF_PORT,
    [ValidateRange(1, 600)] [int] $Attempts = 30,
    [int] $DelaySeconds = 2
)

$ErrorActionPreference = 'Stop'
$endpoints = [ordered]@{
    gateway = $(if ($GatewayPort) { $GatewayPort } else { 8080 })
    auth = $(if ($AuthPort) { $AuthPort } else { 8081 })
    system = $(if ($SystemPort) { $SystemPort } else { 8082 })
    bff = $(if ($BffPort) { $BffPort } else { 8083 })
}
foreach ($port in $endpoints.Values) {
    if ($port -lt 1 -or $port -gt 65535) { throw "Invalid port: $port" }
}

for ($attempt = 1; $attempt -le $Attempts; $attempt++) {
    $failed = @()
    foreach ($entry in $endpoints.GetEnumerator()) {
        $url = "$BaseUrl`:$($entry.Value)/actuator/health"
        try {
            $response = Invoke-RestMethod -Uri $url -Method Get -TimeoutSec 5
            if ($response.status -ne 'UP') { $failed += "$($entry.Key)=status:$($response.status)" }
            else { Write-Host "$($entry.Key)=UP" }
        }
        catch { $failed += "$($entry.Key)=unreachable ($($_.Exception.GetType().Name))" }
    }
    if ($failed.Count -eq 0) { exit 0 }
    if ($attempt -lt $Attempts) { Start-Sleep -Seconds $DelaySeconds }
    Write-Host "Health check attempt $attempt failed: $($failed -join ', ')"
}
throw 'One or more LucidX services did not become healthy.'
