<#
.SYNOPSIS
 Create a Slimeworks release with exactly TWO direct downloads.
.DESCRIPTION
 Local alternative when the owner-approved resource pack is not in Git.
 Requires GitHub CLI (gh) authenticated, an existing version tag,
 a standalone JAR, and a separate RP ZIP. Creates a draft by default.
 -Publish is an explicit public-release opt-in AFTER all approval checks.
.EXAMPLE
 .\scripts\Publish-SlimeworksRelease.ps1 -Version 0.0.1 -JarPath ".\Slimeworks-0.0.1.jar" -ResourcePackPath ".\SlimeworksResourcepack.zip"
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?$')]
    [string]$Version,

    [Parameter(Mandatory = $true)]
    [string]$JarPath,

    [Parameter(Mandatory = $true)]
    [string]$ResourcePackPath,

    [switch]$Publish
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = 'wickidcow/Rebar_Slimeworks'
$tag = "v$Version"
$null = Get-Command gh -ErrorAction Stop
$jarSource = (Resolve-Path -LiteralPath $JarPath -ErrorAction Stop).Path
$packSource = (Resolve-Path -LiteralPath $ResourcePackPath -ErrorAction Stop).Path

if ([IO.Path]::GetExtension($jarSource).ToLowerInvariant() -ne '.jar') {
    throw 'The plugin must be the direct .jar, not a ZIP wrapper containing it.'
}
if ([IO.Path]::GetExtension($packSource).ToLowerInvariant() -ne '.zip') {
    throw 'The resource pack must be a .zip.'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Assert-Contains([string]$Path, [string[]]$Expected) {
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $names = @($zip.Entries | ForEach-Object { $_.FullName })
        foreach ($required in $Expected) {
            if ($names -notcontains $required) {
                throw "Missing $required in $Path"
            }
        }
    }
    finally { $zip.Dispose() }
}
Assert-Contains $jarSource @('paper-plugin.yml', 'META-INF/LICENSE', 'META-INF/COPYRIGHT.md')
Assert-Contains $packSource @('pack.mcmeta', 'CREDITS.md')

$stage = Join-Path ([IO.Path]::GetTempPath()) ('slimeworks-direct-release-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $stage
try {
    $jar = Join-Path $stage "Slimeworks-$Version.jar"
    $pack = Join-Path $stage 'SlimeworksResourcepack.zip'
    Copy-Item -LiteralPath $jarSource -Destination $jar
    Copy-Item -LiteralPath $packSource -Destination $pack

    Write-Host 'Release files (no extra ZIP):'
    Get-FileHash -LiteralPath $jar -Algorithm SHA256 | Format-Table -AutoSize
    Get-FileHash -LiteralPath $pack -Algorithm SHA256 | Format-Table -AutoSize

    $cliArgs = @('release', 'create', $tag, $jar, $pack,
        '--repo', $repo, '--verify-tag',
        '--title', "Slimeworks $Version",
        '--notes', 'Direct plugin JAR and separate resource-pack ZIP. Verify client behavior, world safety and third-party artwork licensing before publishing.')
    if (-not $Publish) {
        Write-Host 'Creating an unpublished DRAFT (recommended for testing).'
        $cliArgs += '--draft'
    }
    else {
        Write-Warning 'Publishing publicly. Only proceed after client/server and artwork permission checks.'
    }
    & gh @cliArgs
    if ($LASTEXITCODE -ne 0) {
        throw "GitHub release creation failed with exit code $LASTEXITCODE"
    }

    $actual = @(& gh release view $tag --repo $repo --json assets --jq '.assets[].name')
    if ($LASTEXITCODE -ne 0) { throw 'Unable to verify release asset names.' }
    $expected = @("Slimeworks-$Version.jar", 'SlimeworksResourcepack.zip')
    $diff = @(Compare-Object -ReferenceObject $expected -DifferenceObject $actual)
    if ($actual.Count -ne 2 -or $diff.Count -gt 0) {
        throw "Unexpected GitHub Release assets: $($actual -join ', ')"
    }
    Write-Host "Verified $tag with precisely two direct assets: $($actual -join ', ')"
}
finally {
    Remove-Item -LiteralPath $stage -Recurse -Force -ErrorAction SilentlyContinue
}
