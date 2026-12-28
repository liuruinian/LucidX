[CmdletBinding()]
param(
    [string] $EnvFile,
    [switch] $Plan
)

$ErrorActionPreference = 'Stop'
if (-not $EnvFile) { $EnvFile = Join-Path $PSScriptRoot '../.env.cloud' }
if (-not (Test-Path -LiteralPath $EnvFile -PathType Leaf)) { throw 'Supply a cloud.env.example based deployment file.' }
$arguments = @((Join-Path $PSScriptRoot 'lucidx.py'), 'cloud', '--env-file', $EnvFile)
if (-not $Plan) { $arguments += '--apply' }
& python @arguments
if ($LASTEXITCODE -ne 0) { throw 'Production Compose operation failed.' }
