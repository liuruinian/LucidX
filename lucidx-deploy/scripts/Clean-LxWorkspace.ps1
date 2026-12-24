<#
.SYNOPSIS
    Preview or remove regenerable LucidX workspace artifacts.

.DESCRIPTION
    Defaults to preview mode. Pass -Apply to delete only allowlisted build,
    test, cache, and scratch artifacts. IDE settings, agent state, local data,
    environment files, source files, and node_modules are always preserved.

    NOTE: ASCII-only on purpose for Windows PowerShell 5.1 compatibility.

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Clean-LxWorkspace.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Clean-LxWorkspace.ps1 -Apply
#>
[CmdletBinding()]
param(
    [string] $Root,
    [switch] $Apply
)

$ErrorActionPreference = 'Stop'

$scriptRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Split-Path -Parent (Split-Path -Parent $scriptRoot)
if ([string]::IsNullOrWhiteSpace($Root)) {
    $Root = $repoRoot
}
if (-not (Test-Path -LiteralPath $Root -PathType Container)) {
    throw "Cleanup root not found: $Root"
}

$fullRoot = (Get-Item -LiteralPath $Root).FullName
$trimmedRoot = $fullRoot.TrimEnd([IO.Path]::DirectorySeparatorChar, [IO.Path]::AltDirectorySeparatorChar)
$trimmedFilesystemRoot = [IO.Path]::GetPathRoot($fullRoot).TrimEnd(
    [IO.Path]::DirectorySeparatorChar, [IO.Path]::AltDirectorySeparatorChar)
if ($trimmedRoot -eq $trimmedFilesystemRoot) {
    throw "Refusing to clean filesystem root: $fullRoot"
}

$preservedDirectories = @('.git', '.idea', '.qoder', '.superpowers', 'node_modules', 'data')
$generatedDirectories = @(
    '.tmp', 'target', 'dist', 'dist-ssr', 'playwright-report',
    'test-results', 'blob-report', 'coverage', '__pycache__'
)

function Get-RelativeCleanupPath {
    param(
        [string] $Base,
        [string] $Path
    )

    $baseWithSeparator = $Base.TrimEnd(
        [IO.Path]::DirectorySeparatorChar, [IO.Path]::AltDirectorySeparatorChar
    ) + [IO.Path]::DirectorySeparatorChar
    $comparison = [StringComparison]::Ordinal
    if ([Environment]::OSVersion.Platform -eq [PlatformID]::Win32NT) {
        $comparison = [StringComparison]::OrdinalIgnoreCase
    }
    if (-not $Path.StartsWith($baseWithSeparator, $comparison)) {
        throw "Refusing path outside cleanup root: $Path"
    }
    return $Path.Substring($baseWithSeparator.Length)
}

$pending = New-Object System.Collections.Generic.Stack[string]
$pending.Push($fullRoot)
$candidates = New-Object System.Collections.Generic.List[object]

while ($pending.Count -gt 0) {
    $directory = $pending.Pop()
    $children = Get-ChildItem -LiteralPath $directory -Force -ErrorAction SilentlyContinue
    foreach ($child in $children) {
        if (($child.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
            continue
        }
        if ($child.PSIsContainer) {
            if ($preservedDirectories -contains $child.Name) {
                continue
            }
            if ($generatedDirectories -contains $child.Name) {
                $candidates.Add($child)
                continue
            }
            $pending.Push($child.FullName)
            continue
        }
        if ($child.Extension -in @('.pyc', '.pyo')) {
            $candidates.Add($child)
        }
    }
}

$sorted = @($candidates | Sort-Object FullName)
$mode = if ($Apply) { 'REMOVED' } else { 'PREVIEW' }
Write-Host "$mode cleanup root: $fullRoot"

foreach ($candidate in $sorted) {
    $relative = Get-RelativeCleanupPath -Base $fullRoot -Path $candidate.FullName
    if ($Apply) {
        if ($candidate.PSIsContainer) {
            Remove-Item -LiteralPath $candidate.FullName -Recurse -Force
        }
        else {
            Remove-Item -LiteralPath $candidate.FullName -Force
        }
    }
    Write-Host "$mode $relative"
}

Write-Host "$mode count: $($sorted.Count)"
