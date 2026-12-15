<#
.SYNOPSIS
    Scan text files for encoding problems (BOM, invalid UTF-8, mojibake, replacement chars).

.DESCRIPTION
    Why this exists: Windows tooling (PowerShell 5.1, cmd, some editors) defaults to GBK and
    silently re-encodes UTF-8 files, producing mojibake. This script is the single place that
    decides whether a file is clean, so a bad edit gets caught before it reaches Nacos or git.

    Checks per file:
      1. BOM                -> UTF-8 BOM is rejected for source/config files (breaks shebangs, diffs)
      2. Invalid UTF-8      -> byte sequence is not valid UTF-8
      3. U+FFFD             -> replacement char, produced by lossy decode
      4. Mojibake markers   -> typical GBK<->UTF-8 double-encoding leading chars

    NOTE: ASCII-only on purpose (PowerShell 5.1 decodes BOM-less UTF-8 as ANSI).

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Test-TextEncoding.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Test-TextEncoding.ps1 -Path .\lucidx-deploy\nacos\config
#>
[CmdletBinding()]
param(
    [string[]] $Path,
    [string[]] $Include = @('*.yaml', '*.yml', '*.java', '*.xml', '*.md', '*.ps1', '*.sql', '*.json', '*.properties', '*.scss', '*.ts', '*.vue'),
    [switch] $AllowBom
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path))
if (-not $Path -or $Path.Count -eq 0) {
    $Path = @($repoRoot)
}

$skipDirPattern = '[\\/](target|node_modules|\.git|dist|logs|data)[\\/]'
# Leading characters produced when UTF-8 CJK bytes get decoded as GBK and re-encoded.
$mojibakeMarkers = @(
    ([char]0x951B).ToString() + [char]0x2033,
    [char]0x95BB,
    ([char]0x9010).ToString() + [char]0x8B8A,
    [char]0x93C2,
    [char]0x9420,
    [char]0x9319,
    [char]0x9583,
    ([char]0x93A4).ToString() + [char]0x8907
)

$strictUtf8 = New-Object System.Text.UTF8Encoding($false, $true)
$problems = New-Object System.Collections.Generic.List[string]
$scanned = 0

foreach ($root in $Path) {
    if (-not (Test-Path $root)) {
        Write-Warning "path not found: $root"
        continue
    }
    $files = Get-ChildItem -Path $root -Recurse -File -Include $Include -ErrorAction SilentlyContinue |
        Where-Object { $_.FullName -notmatch $skipDirPattern }
    foreach ($file in $files) {
        $scanned++
        $bytes = [System.IO.File]::ReadAllBytes($file.FullName)
        if ($bytes.Length -eq 0) { continue }

        $hasBom = ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF)
        if ($hasBom -and -not $AllowBom) {
            $problems.Add("BOM            : $($file.FullName)")
        }

        $offset = if ($hasBom) { 3 } else { 0 }
        try {
            $text = $strictUtf8.GetString($bytes, $offset, $bytes.Length - $offset)
        }
        catch {
            $problems.Add("INVALID-UTF8   : $($file.FullName)")
            continue
        }

        if ($text.IndexOf([char]0xFFFD) -ge 0) {
            $problems.Add("REPLACEMENT    : $($file.FullName)")
        }
        foreach ($marker in $mojibakeMarkers) {
            if ($text.Contains($marker)) {
                $problems.Add("MOJIBAKE($marker): $($file.FullName)")
                break
            }
        }
    }
}

Write-Host "scanned files: $scanned"
if ($problems.Count -eq 0) {
    Write-Host 'OK: no encoding problem found.'
    exit 0
}

Write-Host ("problems: " + $problems.Count)
$problems | ForEach-Object { Write-Host "  $_" }
exit 1
