# Shared by the CLI scripts. Keep the script ASCII for Windows PowerShell 5.1.
function Resolve-LxMaven {
    param([string] $Explicit)
    if ($Explicit) {
        return (Get-Command -Name $Explicit -CommandType Application -ErrorAction Stop).Source
    }
    $command = Get-Command -Name 'mvn' -CommandType Application -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    if ($env:MAVEN_HOME) {
        foreach ($name in 'mvn.cmd', 'mvn') {
            $candidate = Join-Path $env:MAVEN_HOME "bin/$name"
            if (Test-Path -LiteralPath $candidate -PathType Leaf) { return $candidate }
        }
    }
    throw 'Maven is required on PATH or under MAVEN_HOME/bin.'
}

function Get-LxProjectVersion {
    param([string] $Root)
    [xml] $pom = Get-Content -LiteralPath (Join-Path $Root 'pom.xml') -Raw -Encoding UTF8
    $version = [string]$pom.project.version
    if (-not $version) { $version = [string]$pom.project.parent.version }
    if ($version -notmatch '^[A-Za-z0-9][A-Za-z0-9_.-]*$') {
        throw 'The root or parent POM must supply a literal project version.'
    }
    return $version
}
