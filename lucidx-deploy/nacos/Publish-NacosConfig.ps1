# ASCII wrapper for PowerShell 5.1. The Python client sends verified UTF-8 data via HTTPS.
[CmdletBinding()]
param(
    [string] $EnvFile,
    [string] $ConfigDir,
    [string] $Before,
    [switch] $Bootstrap,
    [switch] $WhatIf
)

$ErrorActionPreference = 'Stop'
if (-not $ConfigDir) { $ConfigDir = Join-Path $PSScriptRoot 'config' }
$tool = Join-Path $PSScriptRoot '../scripts/ops_nacos.py'
if ($WhatIf) {
    & python $tool plan --config-dir $ConfigDir
    if ($LASTEXITCODE -ne 0) { throw 'Invalid LucidX templates.' }
    return
}

$original = @{}
try {
    if ($EnvFile) {
        foreach ($line in [IO.File]::ReadAllLines((Resolve-Path -LiteralPath $EnvFile).Path, [Text.Encoding]::UTF8)) {
            if ($line -match '^\s*(NACOS_ADMIN_ORIGIN|NACOS_CONFIG_NAMESPACE|NACOS_GROUP|NACOS_USERNAME|NACOS_PASSWORD)\s*=(.*)$') {
                $key = $Matches[1]
                if (-not $original.ContainsKey($key)) { $original[$key] = [Environment]::GetEnvironmentVariable($key) }
                [Environment]::SetEnvironmentVariable($key, $Matches[2].Trim(), 'Process')
            }
        }
    }
    foreach ($key in 'NACOS_ADMIN_ORIGIN','NACOS_CONFIG_NAMESPACE','NACOS_GROUP','NACOS_USERNAME','NACOS_PASSWORD') {
        if (-not [Environment]::GetEnvironmentVariable($key)) { throw "Missing $key" }
    }
    $arguments = @('--origin', $env:NACOS_ADMIN_ORIGIN, '--namespace', $env:NACOS_CONFIG_NAMESPACE,
                   '--group', $env:NACOS_GROUP, '--config-dir', $ConfigDir)
    if ($Bootstrap) { & python $tool bootstrap @arguments }
    else {
        if (-not $Before) { throw 'Supply -Before with a new protected snapshot path.' }
        & python $tool publish @arguments --before $Before
    }
    if ($LASTEXITCODE -ne 0) { throw 'Nacos publication failed. Check the previous snapshot and readback.' }
}
finally {
    foreach ($key in $original.Keys) { [Environment]::SetEnvironmentVariable($key, $original[$key], 'Process') }
}
