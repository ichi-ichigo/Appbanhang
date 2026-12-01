param()
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$toolDirectory = [IO.Path]::GetFullPath((Join-Path $projectRoot 'build\runtime-tools\globalplatformpro'))
$projectPrefix = [IO.Path]::GetFullPath($projectRoot).TrimEnd('\') + '\'
if (-not $toolDirectory.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Native tool directory escaped the project.'
}
$release = 'v25.10.20'
$expectedSha256 = 'c88e0c5093032ec4571571f5397b6174e56bf632667950fa5bb716338534b122'
$downloadUrl = 'https://github.com/martinpaljak/GlobalPlatformPro/releases/download/v25.10.20/gp.jar'
$targetJar = Join-Path $toolDirectory 'gp.jar'
if (Test-Path -LiteralPath $targetJar -PathType Leaf) {
    $existingHash = (Get-FileHash -LiteralPath $targetJar -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($existingHash -eq $expectedSha256) {
        Write-Output "[OK] GlobalPlatformPro $release da san sang (SHA-256 dung)."
        return
    }
    Write-Output 'gp.jar chua dung hash; dang tai lai ban chinh thuc.'
}
New-Item -ItemType Directory -Path $toolDirectory -Force | Out-Null
$temporaryJar = Join-Path $toolDirectory ('gp.jar.download.' + [Guid]::NewGuid().ToString('N'))
try {
    Write-Output "Dang tai GlobalPlatformPro $release vao build/runtime-tools..."
    Invoke-WebRequest -Uri $downloadUrl -OutFile $temporaryJar -UseBasicParsing -TimeoutSec 120
    $downloadHash = (Get-FileHash -LiteralPath $temporaryJar -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($downloadHash -ne $expectedSha256) {
        throw 'GP_TOOL_INTEGRITY_FAILED: SHA-256 khong khop release chinh thuc.'
    }
    Move-Item -LiteralPath $temporaryJar -Destination $targetJar -Force
    $installedHash = (Get-FileHash -LiteralPath $targetJar -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($installedHash -ne $expectedSha256) { throw 'GP_TOOL_INTEGRITY_FAILED sau khi cai.' }
    [pscustomobject]@{
        release = $release
        sha256 = $expectedSha256
        bytes = (Get-Item -LiteralPath $targetJar).Length
        source = $downloadUrl
        digestSource = 'https://api.github.com/repos/martinpaljak/GlobalPlatformPro/releases/tags/v25.10.20'
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $toolDirectory 'release-info.json') -Encoding UTF8
    Write-Output "[OK] GlobalPlatformPro $release da cai va kiem SHA-256."
} finally {
    if (Test-Path -LiteralPath $temporaryJar -PathType Leaf) {
        $checkedTemporary = [IO.Path]::GetFullPath($temporaryJar)
        if (-not $checkedTemporary.StartsWith($toolDirectory + '\', [StringComparison]::OrdinalIgnoreCase)) {
            throw 'Temporary tool file escaped its directory.'
        }
        Remove-Item -LiteralPath $temporaryJar -Force
    }
}
