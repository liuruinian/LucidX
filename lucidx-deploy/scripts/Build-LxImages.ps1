[CmdletBinding()]
param(
    [string] $Version,
    [string] $Registry = 'lucidx',
    [string] $Maven,
    [string] $Revision,
    [switch] $Plan
)

$ErrorActionPreference = 'Stop'
$arguments = @((Join-Path $PSScriptRoot 'lucidx.py'), 'build')
if ($Version) { $arguments += @('--version', $Version) }
if ($Registry) { $arguments += @('--registry', $Registry) }
if ($Maven) { $arguments += @('--maven', $Maven) }
if ($Revision) { $arguments += @('--revision', $Revision) }
if ($Plan) { $arguments += '--plan' }
& python @arguments
if ($LASTEXITCODE -ne 0) { throw 'LucidX image build failed.' }
