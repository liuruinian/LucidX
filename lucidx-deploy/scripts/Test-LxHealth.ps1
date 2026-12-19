[CmdletBinding()]
param(
    [string] $BaseUrl = 'http://127.0.0.1',
    [int] $Attempts = 30,
    [int] $DelaySeconds = 2
)

$ErrorActionPreference = 'Stop'
$endpoints = [ordered]@{
    gateway = 8080
    auth = 8081
    system = 8082
    bff = 8083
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
        catch { $failed += "$($entry.Key)=unreachable" }
    }
    if ($failed.Count -eq 0) { exit 0 }
    if ($attempt -lt $Attempts) { Start-Sleep -Seconds $DelaySeconds }
    Write-Host "Health check attempt $attempt failed: $($failed -join ', ')"
}
throw 'One or more LucidX services did not become healthy.'
