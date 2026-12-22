[CmdletBinding()]
param(
    [string] $Version,
    [string] $Registry = 'lucidx',
    [string] $Maven,
    [string] $Revision,
    [switch] $Plan
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'LxBuild.ps1')
$deployRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $deployRoot
$services = @('lucidx-auth', 'lucidx-system', 'lucidx-bff', 'lucidx-gateway')
$projectVersion = Get-LxProjectVersion -Root $repoRoot
if (-not $Version) { $Version = $projectVersion }

Push-Location $repoRoot
try {
    if (-not $Plan) {
        if ($Maven) {
            $executable = Resolve-LxMaven -Explicit $Maven
        }
        else {
            $wrapper = if ($env:OS -eq 'Windows_NT') { 'mvnw.cmd' } else { 'mvnw' }
            $executable = Join-Path $repoRoot $wrapper
        }
        foreach ($metadata in 'lucidx-parent/pom.xml', 'lucidx-dependencies/pom.xml') {
            & $executable -B -ntp -N install -f $metadata
            if ($LASTEXITCODE -ne 0) { throw "Metadata install failed for $metadata" }
        }
        & $executable -B -ntp clean package
        if ($LASTEXITCODE -ne 0) { throw "Maven package failed with exit code $LASTEXITCODE" }
    }
    foreach ($service in $services) {
        $jar = "lucidx-services/$service/target/$service-$projectVersion.jar"
        $tag = "$Registry/$service`:$Version"
        if ($Plan) {
            Write-Output "$jar -> $tag"
            continue
        }
        if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) { throw "Jar not found: $jar" }
    }
    if ($Plan) {
        Write-Output "lucidx-fe/dist -> $Registry/frontend`:$Version"
        return
    }
    if (-not $Revision) {
        $Revision = (git rev-parse HEAD)
        if ($LASTEXITCODE -ne 0) { throw 'Supply -Revision with the source archive.' }
        if (git status --porcelain) { $Revision = "local-$Revision" }
    }
    & python .github/scripts/check_runtime_dependencies.py
    if ($LASTEXITCODE -ne 0) { throw 'Packaged dependency check failed.' }
    Push-Location (Join-Path $repoRoot 'lucidx-fe')
    try {
        & npm ci --no-fund --no-audit
        if ($LASTEXITCODE -ne 0) { throw 'Frontend install failed.' }
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
    }
    finally { Pop-Location }
    & python (Join-Path $PSScriptRoot 'quickstart.py') images --registry $Registry --tag $Version --revision $Revision
    if ($LASTEXITCODE -ne 0) { throw 'Image build failed.' }
}
finally { Pop-Location }
