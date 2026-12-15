<#
.SYNOPSIS
    Publish every Data ID under lucidx-deploy/nacos/config to Nacos (reads lucidx-deploy/.env).

.DESCRIPTION
    Credentials are read from .env / environment variables only, never passed on the command line,
    so they never land in shell history or CI logs.

    Nacos 3.2.4 no longer serves the v1 config OpenAPI (/nacos/v1/cs/configs returns 404);
    this script uses the v3 admin API: POST /nacos/v3/admin/cs/config
    with dataId / groupName / namespaceId / content / type.

    ENCODING (this is why the first version produced mojibake inside Nacos):
      * Files are read with [IO.File]::ReadAllText(..., UTF8). Plain `Get-Content -Raw` in
        Windows PowerShell 5.1 decodes BOM-less UTF-8 as ANSI (GBK), corrupting Chinese before
        it ever leaves the machine.
      * The form body is percent-encoded with [Uri]::EscapeDataString (always UTF-8) and sent
        as raw bytes with `charset=UTF-8`, so no layer can re-encode it.
      * After publishing, the script downloads the stored config back and byte-compares it with
        the local file. A mismatch fails the run instead of silently corrupting Nacos.

    NOTE: ASCII-only on purpose (PowerShell 5.1 decodes BOM-less UTF-8 scripts as ANSI).

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\nacos\Publish-NacosConfig.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\nacos\Publish-NacosConfig.ps1 -WhatIf
#>
[CmdletBinding()]
param(
    [string] $EnvFile,
    [string] $ConfigDir,
    [switch] $WhatIf
)

$ErrorActionPreference = 'Stop'

# $PSScriptRoot is not available in param() defaults on PowerShell 5.1, resolve it here.
$scriptRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
if ([string]::IsNullOrWhiteSpace($EnvFile)) {
    $EnvFile = Join-Path $scriptRoot '..\.env'
}
if ([string]::IsNullOrWhiteSpace($ConfigDir)) {
    $ConfigDir = Join-Path $scriptRoot 'config'
}

function Import-DotEnv {
    param([string] $Path)
    if (-not (Test-Path $Path)) {
        throw "env file not found: $Path (copy one from lucidx-deploy/env.example)"
    }
    Get-Content $Path | Where-Object { $_ -match '^\s*[A-Za-z_][A-Za-z0-9_]*\s*=' } | ForEach-Object {
        $name, $value = $_ -split '=', 2
        Set-Item -Path "env:$($name.Trim())" -Value $value.Trim()
    }
}

function Invoke-NacosForm {
    param(
        [string] $Uri,
        [hashtable] $Fields,
        [string] $Method = 'Post'
    )
    $encoded = ($Fields.GetEnumerator() | ForEach-Object {
            "{0}={1}" -f [Uri]::EscapeDataString([string]$_.Key), [Uri]::EscapeDataString([string]$_.Value)
        }) -join '&'
    $payload = [System.Text.Encoding]::UTF8.GetBytes($encoded)
    return Invoke-RestMethod -Method $Method -Uri $Uri -TimeoutSec 30 `
        -ContentType 'application/x-www-form-urlencoded; charset=UTF-8' -Body $payload
}

function Get-NacosConfigContent {
    param([string] $Uri)
    # WebClient with an explicit UTF-8 encoding: Invoke-RestMethod/Invoke-WebRequest decoding
    # depends on response headers and console code page, which is exactly what corrupts CJK.
    $client = New-Object System.Net.WebClient
    $client.Encoding = [System.Text.Encoding]::UTF8
    try {
        $json = $client.DownloadString($Uri) | ConvertFrom-Json
        return [string]$json.data.content
    }
    finally {
        $client.Dispose()
    }
}

Import-DotEnv -Path $EnvFile

foreach ($required in 'NACOS_SERVER_ADDR', 'NACOS_USERNAME', 'NACOS_PASSWORD', 'NACOS_CONFIG_NAMESPACE', 'NACOS_GROUP') {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($required))) {
        throw "missing env var: $required"
    }
}

$baseUri = "http://$env:NACOS_SERVER_ADDR/nacos"
$login = Invoke-NacosForm -Uri "$baseUri/v1/auth/login" -Fields @{
    username = $env:NACOS_USERNAME
    password = $env:NACOS_PASSWORD
}
if (-not $login.accessToken) {
    throw 'nacos login failed: accessToken missing'
}
Write-Host "nacos login ok: $($env:NACOS_SERVER_ADDR) namespace=$($env:NACOS_CONFIG_NAMESPACE) group=$($env:NACOS_GROUP)"

$files = Get-ChildItem -Path $ConfigDir -Filter '*.yaml' | Sort-Object Name
if ($files.Count -eq 0) {
    throw "no yaml config found in: $ConfigDir"
}

$failed = 0
foreach ($file in $files) {
    $dataId = $file.Name
    $content = [System.IO.File]::ReadAllText($file.FullName, [System.Text.Encoding]::UTF8)

    if ($WhatIf) {
        Write-Host "[dry-run] would publish $dataId ($($content.Length) chars)"
        continue
    }

    $response = Invoke-NacosForm -Uri "$baseUri/v3/admin/cs/config" -Fields @{
        dataId      = $dataId
        groupName   = $env:NACOS_GROUP
        namespaceId = $env:NACOS_CONFIG_NAMESPACE
        type        = 'yaml'
        content     = $content
        accessToken = $login.accessToken
    }
    if ($response.code -ne 0) {
        Write-Host "publish failed: $dataId -> $($response.message)"
        $failed++
        continue
    }

    $readBackUri = "$baseUri/v3/admin/cs/config?dataId=$([Uri]::EscapeDataString($dataId))" +
        "&groupName=$([Uri]::EscapeDataString($env:NACOS_GROUP))" +
        "&namespaceId=$([Uri]::EscapeDataString($env:NACOS_CONFIG_NAMESPACE))" +
        "&accessToken=$([Uri]::EscapeDataString($login.accessToken))"
    $stored = Get-NacosConfigContent -Uri $readBackUri
    if ($stored -ne $content) {
        Write-Host "verify failed: $dataId (stored $($stored.Length) chars, local $($content.Length) chars)"
        $failed++
        continue
    }
    Write-Host "published and verified $dataId ($($content.Length) chars)"
}

if ($failed -gt 0) {
    throw "$failed config(s) failed; see messages above"
}
Write-Host 'all Data IDs published and verified.'
