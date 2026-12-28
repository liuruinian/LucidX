[CmdletBinding()]
param(
    [string] $Version = '1.24.0',
    [string] $Destination = (Join-Path ([IO.Path]::GetTempPath()) "lucidx-psscriptanalyzer-$Version")
)

$ErrorActionPreference = 'Stop'
$manifest = Join-Path $PSScriptRoot "PSScriptAnalyzer-$Version.sha256"
if (-not (Test-Path -LiteralPath $manifest -PathType Leaf)) {
    throw "Missing PSScriptAnalyzer hash manifest: $manifest"
}

Save-Module -Name PSScriptAnalyzer -RequiredVersion $Version -Repository PSGallery -Path $Destination -Force
$moduleRoot = Join-Path (Join-Path $Destination 'PSScriptAnalyzer') $Version
if (-not (Test-Path -LiteralPath (Join-Path $moduleRoot 'PSScriptAnalyzer.psd1') -PathType Leaf)) {
    throw "PSScriptAnalyzer $Version was not saved to the expected path"
}

$expected = @{}
foreach ($line in Get-Content -LiteralPath $manifest) {
    if ($line -match '^([a-f0-9]{64})  (.+)$') {
        $expected[$matches[2]] = $matches[1]
    }
    elseif ($line -notmatch '^\s*$') {
        throw "Invalid PSScriptAnalyzer hash manifest entry: $line"
    }
}
if ($expected.Count -eq 0) {
    throw 'PSScriptAnalyzer hash manifest is empty'
}

$actual = @{}
foreach ($file in Get-ChildItem -LiteralPath $moduleRoot -Recurse -File) {
    $relative = $file.FullName.Substring($moduleRoot.Length).TrimStart('\', '/').Replace('\', '/')
    $actual[$relative] = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
}

$missing = @($expected.Keys | Where-Object { -not $actual.ContainsKey($_) })
$extra = @($actual.Keys | Where-Object { -not $expected.ContainsKey($_) })
if ($missing.Count -gt 0 -or $extra.Count -gt 0) {
    throw "PSScriptAnalyzer file set differs from the hash manifest; missing=$($missing -join ',') extra=$($extra -join ',')"
}
foreach ($relative in $expected.Keys) {
    if ($actual[$relative] -ne $expected[$relative]) {
        throw "PSScriptAnalyzer hash mismatch: $relative"
    }
}

Write-Output $moduleRoot
