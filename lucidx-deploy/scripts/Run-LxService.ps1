<#
.SYNOPSIS
    Load lucidx-deploy/.env into the current process and run one LucidX service.

.DESCRIPTION
    Keeps credentials out of the repo and out of the command line.
    Nacos / PostgreSQL / Redis endpoints come from .env (see lucidx-deploy/env.example).

    NOTE: ASCII-only on purpose (Windows PowerShell 5.1 decodes BOM-less UTF-8 as ANSI).

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Run-LxService.ps1 -Service lucidx-system
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Run-LxService.ps1 -Service lucidx-system -Jar
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('lucidx-system', 'lucidx-auth', 'lucidx-gateway', 'lucidx-bff')]
    [string] $Service,
    [string] $EnvFile,
    [switch] $Jar,
    [switch] $SkipBuild
)

$ErrorActionPreference = 'Stop'

$scriptRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$deployRoot = Split-Path -Parent $scriptRoot
$repoRoot = Split-Path -Parent $deployRoot
. (Join-Path $PSScriptRoot 'LxBuild.ps1')
$projectVersion = Get-LxProjectVersion -Root $repoRoot
if ([string]::IsNullOrWhiteSpace($EnvFile)) {
    $EnvFile = Join-Path $deployRoot '.env'
}

if (-not (Test-Path $EnvFile)) {
    throw "env file not found: $EnvFile (copy one from lucidx-deploy/env.example)"
}
Get-Content -LiteralPath $EnvFile -Encoding UTF8 | Where-Object { $_ -match '^\s*[A-Za-z_][A-Za-z0-9_]*\s*=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    Set-Item -Path "env:$($name.Trim())" -Value $value.Trim()
}

$pom = Join-Path $repoRoot "lucidx-services\$Service\pom.xml"
if (-not (Test-Path $pom)) {
    throw "service pom not found: $pom"
}

Push-Location $repoRoot
try {
    if (-not $SkipBuild) {
        & (Resolve-LxMaven) -B -ntp -Punit-tests install
        if ($LASTEXITCODE -ne 0) { throw "maven build failed: $LASTEXITCODE" }
    }
    if ($Jar) {
        $jarPath = Join-Path $repoRoot "lucidx-services\$Service\target\$Service-$projectVersion.jar"
        if (-not (Test-Path $jarPath)) { throw "jar not found: $jarPath" }
        & java '-Dfile.encoding=UTF-8' -jar $jarPath
    }
    else {
        & (Resolve-LxMaven) -B -pl "lucidx-services/$Service" spring-boot:run
    }
}
finally {
    Pop-Location
}
