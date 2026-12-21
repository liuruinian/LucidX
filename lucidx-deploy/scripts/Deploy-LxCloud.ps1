[CmdletBinding()]
param(
    [string] $EnvFile = '',
    [string] $Version = 'latest',
    [string] $Registry = 'lucidx',
    [switch] $Build
)

$ErrorActionPreference = 'Stop'
$deployRoot = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($EnvFile)) { $EnvFile = Join-Path $deployRoot '.env.cloud' }
if (-not (Test-Path $EnvFile)) { throw "Cloud env file not found: $EnvFile. Copy cloud.env.example and fill secrets." }

if ($Build) {
    & (Join-Path $PSScriptRoot 'Build-LxImages.ps1') -Version $Version -Registry $Registry
    if ($LASTEXITCODE -ne 0) { throw 'Image build failed.' }
}

$compose = Join-Path $deployRoot 'docker-compose.saas.yaml'
$env:LUCIDX_ENV_FILE = (Resolve-Path -LiteralPath $EnvFile).Path
$env:LUCIDX_VERSION = $Version
$env:LUCIDX_REGISTRY = $Registry
& docker compose --env-file $EnvFile -f $compose up -d
if ($LASTEXITCODE -ne 0) { throw 'Docker Compose deployment failed.' }
& (Join-Path $PSScriptRoot 'Test-LxHealth.ps1')
